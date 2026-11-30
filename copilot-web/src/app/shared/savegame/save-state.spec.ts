import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import type { FactorySnapshotDto } from '../../api/generated';
import { UNAVAILABLE_DETAIL } from '../../api/problem';
import type { SaveReadResult } from './save-read-result';
import { MAX_SAVE_BYTES, SAVE_READER_WORKER_FACTORY, SaveState, type SaveReaderWorker } from './save-state';

/** Worker doublé : garde ce qu'on lui envoie, et répond quand le test le décide. */
class FakeWorker implements SaveReaderWorker {
  onmessage: ((event: MessageEvent<SaveReadResult>) => void) | null = null;
  onerror: ((event: ErrorEvent) => void) | null = null;
  onmessageerror: ((event: MessageEvent) => void) | null = null;
  received: ArrayBuffer | undefined;
  terminated = false;

  postMessage(buffer: ArrayBuffer): void {
    this.received = buffer;
  }

  terminate(): void {
    this.terminated = true;
  }

  reply(result: SaveReadResult): void {
    this.onmessage?.({ data: result } as MessageEvent<SaveReadResult>);
  }

  fail(): void {
    this.onerror?.(new ErrorEvent('error'));
  }
}

const SNAPSHOT: FactorySnapshotDto = {
  schematicIds: ['Schematic_1-1_C'],
  machines: [
    {
      kind: 'PRODUCTION',
      machineId: 'Build_ConstructorMk1_C',
      recipeId: 'Recipe_IronPlate_C',
      clock: 1,
      position: { x: 0, y: 0, z: 0 },
      inputs: [],
      outputs: [],
    },
  ],
};
const OTHER_SNAPSHOT: FactorySnapshotDto = { schematicIds: ['Schematic_2-1_C'], machines: [] };

/** Contenu d'un tableau de bord : seule son identité compte ici, sa forme est celle du serveur. */
const REPORT = { balance: [], marker: 'rapport' };

const READ_FAILED = 'La lecture de la sauvegarde a échoué.';
const file = (name = 'partie.sav', content = 'octets') => new File([content], name);

describe('SaveState', () => {
  let http: HttpTestingController;
  let state: SaveState;
  let workers: FakeWorker[];
  let createWorker: () => SaveReaderWorker;

  // whenStable() attendrait la fin des requêtes ouvertes : on avance plutôt d'une macrotâche entre deux ticks.
  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  /** Lit un fichier jusqu'à ce que le worker ait reçu son contenu. */
  const readUntilWorker = async (source = file()) => {
    state.read(source);
    await settle();
    return workers[workers.length - 1];
  };

  /** Lit un fichier et fait répondre le worker : le relevé part au serveur. */
  const readSnapshot = async (snapshot = SNAPSHOT, source = file()) => {
    const worker = await readUntilWorker(source);
    worker.reply({ ok: true, snapshot });
    await settle();
    return worker;
  };

  const answerReport = async (body: object, status = 200) => {
    http.expectOne({ method: 'POST', url: '/api/factory-reports' }).flush(body, {
      status,
      statusText: status === 200 ? 'OK' : 'Erreur',
    });
    await settle();
  };

  const configure = (createWorker: () => SaveReaderWorker) => {
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting(), { provide: SAVE_READER_WORKER_FACTORY, useValue: createWorker }],
    });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(SaveState);
  };

  beforeEach(() => {
    workers = [];
    createWorker = () => {
      const worker = new FakeWorker();
      workers.push(worker);
      return worker;
    };
    configure(() => createWorker());
  });

  afterEach(() => http.verify());

  it('ne lit rien et n’envoie rien avant un dépôt', async () => {
    await settle();

    http.expectNone('/api/factory-reports');
    expect(state.phase()).toBe('idle');
    expect(state.fileName()).toBeUndefined();
    expect(state.snapshot()).toBeUndefined();
    expect(state.report()).toBeUndefined();
    expect(state.problem()).toBeUndefined();
  });

  describe('lecture réussie', () => {
    it('lit le fichier dans le worker, puis envoie le relevé au serveur et affiche le tableau', async () => {
      state.read(file('partie.sav'));

      expect(state.phase()).toBe('reading');
      expect(state.fileName()).toBe('partie.sav');

      await settle();
      expect(workers).toHaveLength(1);
      expect(workers[0].received?.byteLength).toBe('octets'.length);
      expect(state.phase()).toBe('reading');
      http.expectNone('/api/factory-reports');

      workers[0].reply({ ok: true, snapshot: SNAPSHOT });
      await settle();
      expect(state.phase()).toBe('computing');
      expect(state.snapshot()).toEqual(SNAPSHOT);
      expect(state.report()).toBeUndefined();

      await answerReport(REPORT);
      expect(state.phase()).toBe('ready');
      expect(state.report()).toEqual(REPORT);
      expect(state.problem()).toBeUndefined();
    });

    it('envoie au serveur le relevé seul, pas le fichier', async () => {
      await readSnapshot();

      const request = http.expectOne({ method: 'POST', url: '/api/factory-reports' });
      expect(request.request.body).toEqual(SNAPSHOT);
      request.flush(REPORT);
    });

    it('libère le worker dès qu’il a répondu', async () => {
      const worker = await readSnapshot();

      expect(worker.terminated).toBe(true);
      await answerReport(REPORT);
    });
  });

  describe('erreurs de lecture', () => {
    it.each([
      ['not-a-save', "Ce fichier n'est pas une sauvegarde lisible de Satisfactory."],
      ['no-progression', 'Cette sauvegarde ne contient pas de progression.'],
      ['failed', READ_FAILED],
    ] as const)('refuse un fichier dont la lecture échoue pour « %s », avec un message en français', async (reason, message) => {
      const worker = await readUntilWorker(file('mauvais.sav'));

      worker.reply({ ok: false, reason });
      await settle();

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'read', message });
      expect(state.fileName()).toBe('mauvais.sav');
      expect(state.snapshot()).toBeUndefined();
      expect(state.report()).toBeUndefined();
      expect(worker.terminated).toBe(true);
      http.expectNone('/api/factory-reports');
    });

    it('invite à recharger la page quand le worker plante avant toute réponse (script introuvable)', async () => {
      const worker = await readUntilWorker();

      worker.fail();
      await settle();

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({
        kind: 'read',
        message: "Le lecteur de sauvegarde n'a pas pu se charger. Rechargez la page.",
      });
    });

    it('ne signale rien quand le worker plante après avoir répondu (la lecture a abouti)', async () => {
      const worker = await readUntilWorker();
      worker.reply({ ok: true, snapshot: SNAPSHOT });
      await settle();

      worker.fail();
      await settle();

      expect(state.problem()).toBeUndefined();
      http.expectOne('/api/factory-reports').flush(REPORT);
    });

    it('signale un échec quand le message du worker ne peut pas être lu', async () => {
      const worker = await readUntilWorker();

      worker.onmessageerror?.(new MessageEvent('messageerror'));
      await settle();

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'read', message: READ_FAILED });
    });

    it('signale un échec quand le worker ne peut pas être créé', async () => {
      createWorker = () => {
        throw new Error('Worker indisponible');
      };

      state.read(file());
      await settle();

      expect(state.problem()).toEqual({ kind: 'read', message: READ_FAILED });
    });

    it('signale un échec quand le fichier ne peut pas être lu', async () => {
      const unreadable = file();
      vi.spyOn(unreadable, 'arrayBuffer').mockRejectedValue(new Error('NotReadableError'));

      state.read(unreadable);
      await settle();

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'read', message: READ_FAILED });
      expect(workers).toHaveLength(0);
    });

    it('refuse un fichier de plus de 500 Mo avant de le lire', async () => {
      const huge = file('enorme.sav');
      Object.defineProperty(huge, 'size', { value: MAX_SAVE_BYTES + 1 });
      const read = vi.spyOn(huge, 'arrayBuffer');

      state.read(huge);
      await settle();

      expect(read).not.toHaveBeenCalled();
      expect(workers).toHaveLength(0);
      expect(state.phase()).toBe('error');
      expect(state.fileName()).toBe('enorme.sav');
      expect(state.problem()).toEqual({
        kind: 'read',
        message: 'Ce fichier dépasse 500 Mo : il est trop gros pour être lu dans le navigateur.',
      });
    });

    it('accepte un fichier de 500 Mo pile', async () => {
      const limit = file();
      Object.defineProperty(limit, 'size', { value: MAX_SAVE_BYTES });

      await readUntilWorker(limit);

      expect(workers).toHaveLength(1);
      expect(state.phase()).toBe('reading');
    });
  });

  describe('erreurs du serveur (D-36)', () => {
    it('rend les erreurs de champ d’un 400 invalid-request', async () => {
      const body = {
        type: '/problems/invalid-request',
        title: 'Requête invalide',
        status: 400,
        detail: 'Le relevé est invalide.',
        errors: [{ field: 'machines[0].clock', message: 'doit être dans ]0 ; 2,5]' }],
      };
      await readSnapshot();

      await answerReport(body, 400);

      expect(state.phase()).toBe('error');
      expect(state.report()).toBeUndefined();
      expect(state.problem()).toEqual({
        kind: 'api',
        problem: {
          kind: 'invalid-request',
          detail: 'Le relevé est invalide.',
          fieldErrors: [{ field: 'machines[0].clock', message: 'doit être dans ]0 ; 2,5]' }],
        },
      });
      expect(state.snapshot()).toEqual(SNAPSHOT);
    });

    it('rend le détail d’un 413 : relevé de plus de 16 Mo', async () => {
      const body = {
        type: '/problems/payload-too-large',
        title: 'Corps trop gros',
        status: 413,
        detail: 'Le relevé dépasse 16 Mo.',
      };
      await readSnapshot();

      await answerReport(body, 413);

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'api', problem: { kind: 'refused', detail: 'Le relevé dépasse 16 Mo.' } });
    });

    it('rend « Le serveur ne répond pas. » pour un 500', async () => {
      await readSnapshot();

      await answerReport({ type: '/problems/internal-error', title: 'Erreur interne', status: 500 }, 500);

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'api', problem: { kind: 'unavailable', detail: UNAVAILABLE_DETAIL } });
    });

    it('rend « Le serveur ne répond pas. » quand le réseau tombe', async () => {
      await readSnapshot();

      http.expectOne('/api/factory-reports').error(new ProgressEvent('error'));
      await settle();

      expect(state.phase()).toBe('error');
      expect(state.problem()).toEqual({ kind: 'api', problem: { kind: 'unavailable', detail: UNAVAILABLE_DETAIL } });
    });
  });

  describe('nouvelle lecture', () => {
    it('remplace la sauvegarde précédente : le tableau disparaît dès le nouveau dépôt', async () => {
      await readSnapshot();
      await answerReport(REPORT);
      expect(state.phase()).toBe('ready');

      state.read(file('autre.sav'));

      expect(state.phase()).toBe('reading');
      expect(state.fileName()).toBe('autre.sav');
      expect(state.snapshot()).toBeUndefined();
      expect(state.report()).toBeUndefined();
      await settle();
      http.expectNone('/api/factory-reports');
    });

    it('ignore la réponse tardive du worker de la lecture remplacée', async () => {
      const first = await readUntilWorker(file('premiere.sav'));
      const second = await readUntilWorker(file('seconde.sav'));

      expect(first.terminated).toBe(true);
      first.reply({ ok: true, snapshot: SNAPSHOT });
      await settle();

      expect(state.phase()).toBe('reading');
      expect(state.snapshot()).toBeUndefined();
      http.expectNone('/api/factory-reports');

      second.reply({ ok: true, snapshot: OTHER_SNAPSHOT });
      await settle();
      expect(state.snapshot()).toEqual(OTHER_SNAPSHOT);
      expect(state.fileName()).toBe('seconde.sav');
      await answerReport(REPORT);
      expect(state.phase()).toBe('ready');
    });

    it('ignore l’échec tardif de la lecture remplacée', async () => {
      const first = await readUntilWorker(file('premiere.sav'));
      await readUntilWorker(file('seconde.sav'));

      first.reply({ ok: false, reason: 'not-a-save' });
      first.fail();
      await settle();

      expect(state.phase()).toBe('reading');
      expect(state.problem()).toBeUndefined();
    });

    it('abandonne le calcul en cours : la réponse tardive du serveur ne remplace pas le nouveau tableau', async () => {
      await readSnapshot(SNAPSHOT, file('premiere.sav'));
      const stale = http.expectOne('/api/factory-reports');

      const second = await readUntilWorker(file('seconde.sav'));
      second.reply({ ok: true, snapshot: OTHER_SNAPSHOT });
      await settle();

      expect(stale.cancelled).toBe(true);
      await answerReport({ marker: 'seconde' });
      expect(state.report()).toEqual({ marker: 'seconde' });
      expect(state.snapshot()).toEqual(OTHER_SNAPSHOT);
    });

    it('efface l’erreur de lecture de la lecture précédente', async () => {
      const first = await readUntilWorker();
      first.reply({ ok: false, reason: 'not-a-save' });
      await settle();
      expect(state.phase()).toBe('error');

      state.read(file('bonne.sav'));

      expect(state.problem()).toBeUndefined();
      expect(state.phase()).toBe('reading');
    });

    it('efface l’erreur du serveur de la lecture précédente', async () => {
      await readSnapshot();
      await answerReport({ type: '/problems/internal-error', status: 500 }, 500);
      expect(state.phase()).toBe('error');

      state.read(file('bonne.sav'));

      expect(state.problem()).toBeUndefined();
      expect(state.phase()).toBe('reading');
    });
  });

  describe('clear', () => {
    it('oublie la sauvegarde et le tableau', async () => {
      await readSnapshot();
      await answerReport(REPORT);

      state.clear();
      await settle();

      expect(state.phase()).toBe('idle');
      expect(state.fileName()).toBeUndefined();
      expect(state.snapshot()).toBeUndefined();
      expect(state.report()).toBeUndefined();
      expect(state.problem()).toBeUndefined();
    });

    it('abandonne la lecture en cours : le worker est arrêté et sa réponse tardive est ignorée', async () => {
      const worker = await readUntilWorker();

      state.clear();
      worker.reply({ ok: true, snapshot: SNAPSHOT });
      await settle();

      expect(worker.terminated).toBe(true);
      expect(state.phase()).toBe('idle');
      expect(state.snapshot()).toBeUndefined();
      http.expectNone('/api/factory-reports');
    });

    it('abandonne le calcul en cours', async () => {
      await readSnapshot();
      const pending = http.expectOne('/api/factory-reports');

      state.clear();
      await settle();

      expect(pending.cancelled).toBe(true);
      expect(state.phase()).toBe('idle');
    });

    it('efface l’erreur de lecture', async () => {
      const worker = await readUntilWorker();
      worker.reply({ ok: false, reason: 'failed' });
      await settle();

      state.clear();

      expect(state.phase()).toBe('idle');
      expect(state.problem()).toBeUndefined();
      expect(state.fileName()).toBeUndefined();
    });

    it('ne lit pas un fichier dont le contenu arrive après l’effacement', async () => {
      state.read(file());
      state.clear();
      await settle();

      expect(workers).toHaveLength(0);
      expect(state.phase()).toBe('idle');
    });
  });
});
