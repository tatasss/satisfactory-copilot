import { InjectionToken, Service, computed, inject, signal } from '@angular/core';

import { reportResource } from '../../api/generated/@angular/common.gen';
import type { FactoryReportDto, FactorySnapshotDto } from '../../api/generated';
import { type Problem, toProblem } from '../../api/problem';
import type { SaveReadFailure, SaveReadResult } from './save-read-result';

/** Où en est la sauvegarde : lue par le worker (`reading`), relevé envoyé au serveur (`computing`), tableau prêt. */
export type SavePhase = 'idle' | 'reading' | 'computing' | 'ready' | 'error';

/** Pourquoi il n'y a pas de tableau : la lecture du fichier (message en français) ou une erreur du serveur (D-36). */
export type SaveProblem = { kind: 'read'; message: string } | { kind: 'api'; problem: Problem };

/** Ce que {@link SaveState} utilise d'un `Worker` ; la fabrique des tests le double (jsdom n'a pas de `Worker`). */
export interface SaveReaderWorker {
  onmessage: ((event: MessageEvent<SaveReadResult>) => void) | null;
  onerror: ((event: ErrorEvent) => void) | null;
  onmessageerror: ((event: MessageEvent) => void) | null;
  postMessage(buffer: ArrayBuffer, transfer: Transferable[]): void;
  terminate(): void;
}

/**
 * Crée le worker de lecture (un par lecture). Le `new Worker(new URL(…))` doit rester écrit ainsi : le build y repère
 * le worker, le met dans son propre chunk et y range la bibliothèque (D-114, vérifié par `web.yml`).
 */
export const SAVE_READER_WORKER_FACTORY = new InjectionToken<() => SaveReaderWorker>('SAVE_READER_WORKER_FACTORY', {
  providedIn: 'root',
  factory: () => () => new Worker(new URL('./save-reader.worker', import.meta.url), { type: 'module' }),
});

/** Taille au-delà de laquelle un fichier est refusé avant lecture : il tiendrait mal en mémoire dans le navigateur. */
export const MAX_SAVE_BYTES = 500 * 1024 * 1024;

const READ_MESSAGES: Record<SaveReadFailure | 'too-big' | 'worker-unavailable', string> = {
  'not-a-save': "Ce fichier n'est pas une sauvegarde lisible de Satisfactory.",
  'no-progression': 'Cette sauvegarde ne contient pas de progression.',
  failed: 'La lecture de la sauvegarde a échoué.',
  'worker-unavailable': "Le lecteur de sauvegarde n'a pas pu se charger. Rechargez la page.",
  'too-big': 'Ce fichier dépasse 500 Mo : il est trop gros pour être lu dans le navigateur.',
};

/**
 * Sauvegarde déposée par le joueur et tableau de bord qui en découle (D-114, D-120). Partagé par « Mon usine » et par
 * le planificateur, qui y prend la progression ; il est dans `shared/` pour que le second n'importe pas `factory/`.
 * Tout reste en mémoire : après un rechargement, on redépose le fichier.
 *
 * Le fichier est lu dans un Web Worker, qui ne renvoie que le relevé d'usine ; seul ce relevé part au serveur.
 */
@Service()
export class SaveState {
  private readonly createWorker = inject(SAVE_READER_WORKER_FACTORY);

  private readonly name = signal<string | undefined>(undefined);
  private readonly reading = signal(false);
  private readonly readProblem = signal<string | undefined>(undefined);
  private readonly extracted = signal<FactorySnapshotDto | undefined>(undefined);

  private readonly computation = reportResource(() => {
    const body = this.extracted();
    return body ? { body } : undefined;
  });

  /** Lecture en cours ou dernière lecture : sert à ignorer la réponse tardive d'une lecture remplacée. */
  private generation = 0;
  private worker: SaveReaderWorker | undefined;

  /** Nom du fichier déposé, y compris quand sa lecture échoue ; `undefined` avant un dépôt et après {@link clear}. */
  readonly fileName = this.name.asReadonly();

  /** Relevé d'usine lu dans la sauvegarde, une fois la lecture réussie. */
  readonly snapshot = this.extracted.asReadonly();

  readonly report = computed<FactoryReportDto | undefined>(() =>
    this.computation.hasValue() ? this.computation.value() : undefined,
  );

  readonly phase = computed<SavePhase>(() => {
    if (this.readProblem() !== undefined) {
      return 'error';
    }
    if (this.reading()) {
      return 'reading';
    }
    if (this.extracted() === undefined) {
      return 'idle';
    }
    switch (this.computation.status()) {
      case 'error':
        return 'error';
      case 'resolved':
      case 'local':
        return 'ready';
      default:
        return 'computing';
    }
  });

  readonly problem = computed<SaveProblem | undefined>(() => {
    const message = this.readProblem();
    if (message !== undefined) {
      return { kind: 'read', message };
    }
    return this.computation.status() === 'error'
      ? { kind: 'api', problem: toProblem(this.computation.error()) }
      : undefined;
  });

  /**
   * Lit une sauvegarde et en calcule le tableau ; elle remplace la précédente, dont la lecture ou le calcul en cours
   * est abandonné (sa réponse tardive est ignorée). Un fichier de plus de 500 Mo est refusé avant lecture.
   */
  read(file: File): void {
    const generation = this.reset();
    this.name.set(file.name);
    if (file.size > MAX_SAVE_BYTES) {
      this.readProblem.set(READ_MESSAGES['too-big']);
      return;
    }
    this.reading.set(true);
    void this.load(file, generation);
  }

  /** Oublie la sauvegarde : le fichier, le relevé, le tableau et l'erreur. */
  clear(): void {
    this.reset();
  }

  /** Abandonne la lecture en cours et vide l'état ; rend le numéro de la lecture qui commence. */
  private reset(): number {
    this.worker?.terminate();
    this.worker = undefined;
    this.name.set(undefined);
    this.reading.set(false);
    this.readProblem.set(undefined);
    this.extracted.set(undefined);
    return ++this.generation;
  }

  private async load(file: File, generation: number): Promise<void> {
    let buffer: ArrayBuffer;
    try {
      buffer = await file.arrayBuffer();
    } catch {
      this.fail(generation, 'failed');
      return;
    }
    if (generation !== this.generation) {
      return;
    }
    try {
      const worker = this.createWorker();
      this.worker = worker;
      let answered = false;
      worker.onmessage = ({ data }) => {
        answered = true;
        this.finish(generation, data);
      };
      // Une erreur avant toute réponse : le script du worker n'a pas pu se charger (chunk absent après un déploiement).
      worker.onerror = () => {
        if (!answered) {
          this.fail(generation, 'worker-unavailable');
        }
      };
      worker.onmessageerror = () => this.fail(generation, 'failed');
      worker.postMessage(buffer, [buffer]);
    } catch {
      this.fail(generation, 'failed');
    }
  }

  private finish(generation: number, result: SaveReadResult): void {
    if (generation !== this.generation) {
      return;
    }
    if (!result.ok) {
      this.fail(generation, result.reason);
      return;
    }
    this.endWorker();
    this.reading.set(false);
    this.extracted.set(result.snapshot);
  }

  private fail(generation: number, reason: SaveReadFailure | 'worker-unavailable'): void {
    if (generation !== this.generation) {
      return;
    }
    this.endWorker();
    this.reading.set(false);
    this.readProblem.set(READ_MESSAGES[reason]);
  }

  /** Libère le worker, et avec lui la sauvegarde lue en mémoire. */
  private endWorker(): void {
    this.worker?.terminate();
    this.worker = undefined;
  }
}
