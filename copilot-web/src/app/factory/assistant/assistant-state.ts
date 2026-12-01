import { DestroyRef, Service, computed, effect, inject, signal, untracked } from '@angular/core';

import { statusResource } from '../../api/generated/@angular/common.gen';
import type {
  AssistantDoneEvent,
  AssistantErrorEvent,
  AssistantRequestDto,
  AssistantUsageDto,
  FactoryReportDto,
  FieldErrorDto,
} from '../../api/generated';
import { UNAVAILABLE_DETAIL } from '../../api/problem';
import { SaveState } from '../../shared/savegame/save-state';
import { AssistantRequestError, AssistantStream, type AssistantStreamEvent } from './assistant-stream';

/** Où en est un échange : réponse en cours, finie, coupée (arrêt, erreur en cours de flux, fin sans `done`) ou en erreur sans texte. */
export type ExchangeState = 'streaming' | 'done' | 'interrupted' | 'error';

/**
 * Pourquoi un échange n'a pas de réponse complète (D-134, D-138). `message` est en français, à afficher tel quel ;
 * `fieldErrors` n'est rempli que pour `invalid-request`. `retryAfter` : secondes avant de réessayer, quand le serveur les donne.
 */
export interface AssistantProblem {
  kind:
    | 'invalid-request'
    | 'conversation-too-long'
    | 'too-large'
    | 'busy'
    | 'unavailable'
    | 'unreachable'
    | 'stream'
    | 'refusal';
  message: string;
  retryable: boolean;
  retryAfter?: number;
  fieldErrors: FieldErrorDto[];
}

/** Une question et sa réponse, telles que le fil les affiche. */
export interface AssistantExchange {
  /** Numéro unique, pour le `track` du fil. */
  readonly id: number;
  readonly question: string;
  /** Réponse en markdown, qui s'allonge pendant `streaming`. */
  readonly answer: string;
  readonly state: ExchangeState;
  /** Texte français de l'outil en cours d'appel (« Calcul d'un plan… »), tant que la réponse n'a pas repris. */
  readonly toolLabel?: string;
  /** Tokens consommés : à la fin (`done`), ou avant l'erreur (événement `error`) ; absent s'il n'y en a pas. */
  readonly usage?: AssistantUsageDto;
  /** Id du modèle qui a répondu (`done`). */
  readonly model?: string;
  readonly toolCalls?: number;
  /** `END`, `MAX_TOKENS` (réponse coupée) ou `REFUSAL` ; seulement après `done`. */
  readonly stop?: AssistantDoneEvent['stop'];
  readonly problem?: AssistantProblem;
}

/** Ligne d'information laissée par l'effacement de la conversation quand le rapport change (D-136). */
export const NEW_REPORT_NOTICE = 'Nouvelle sauvegarde : la conversation précédente a été effacée.';

const PREFERENCE_KEYS = { model: 'copilot.assistant.model', effort: 'copilot.assistant.effort' } as const;

const MESSAGES = {
  tooLong: 'Conversation trop longue.',
  refused: 'Requête refusée par le serveur.',
  refusal: "L'assistant n'a pas pu répondre à cette question.",
  noAnswer: 'Le service ne répond pas.',
  unavailable: "L'assistant est indisponible : aucune clé API.",
} as const;

/** Lit une préférence ; `localStorage` peut manquer ou lever (navigation privée, stockage bloqué). */
function readPreference(key: string): string | undefined {
  try {
    return globalThis.localStorage?.getItem(key) ?? undefined;
  } catch {
    return undefined;
  }
}

function writePreference(key: string, value: string): void {
  try {
    globalThis.localStorage?.setItem(key, value);
  } catch {
    // Stockage indisponible : le choix vaut pour cette visite seulement.
  }
}

const problem = (
  kind: AssistantProblem['kind'],
  message: string,
  retryable: boolean,
  extra: Partial<Pick<AssistantProblem, 'retryAfter' | 'fieldErrors'>> = {},
): AssistantProblem => ({ kind, message, retryable, fieldErrors: [], ...extra });

/** Traduit un échec avant le flux (D-134, D-138) ; tout ce qui n'est pas une réponse HTTP lisible est « le serveur ne répond pas ». */
function problemOfRequest(error: unknown): AssistantProblem {
  if (!(error instanceof AssistantRequestError) || error.kind === 'network' || (error.status ?? 0) >= 500) {
    return problem('unreachable', UNAVAILABLE_DETAIL, true);
  }
  const detail = error.problem?.detail ?? MESSAGES.refused;
  switch (error.problem?.type) {
    case '/problems/conversation-too-long':
      return problem('conversation-too-long', MESSAGES.tooLong, false);
    case '/problems/assistant-busy':
      return problem('busy', detail, true);
  }
  if (error.status === 413) {
    return problem('too-large', detail, false);
  }
  if (error.status === 429) {
    return problem('busy', detail, true);
  }
  return problem('invalid-request', detail, false, { fieldErrors: error.problem?.errors ?? [] });
}

/** L'événement `error` du flux : le `detail` est déjà en français, `retryable` et `retryAfter` viennent du serveur. */
function problemOfEvent(event: AssistantErrorEvent): AssistantProblem {
  return problem('stream', event.detail, event.retryable, { retryAfter: event.retryAfter ?? undefined });
}

type Mutable<T> = { -readonly [K in keyof T]: T[K] };

/**
 * État de l'assistant de « Mon usine » (D-132 à D-136) : statut du serveur, conversation, choix du modèle et de
 * l'effort. Fourni à la racine comme `SaveState`, dont il prend le rapport : la conversation survit à un changement de
 * panneau ou de page, jamais à un autre rapport. Tout reste en mémoire (D-120), sauf les deux préférences, gardées dans
 * `localStorage`.
 */
@Service()
export class AssistantState {
  private readonly stream = inject(AssistantStream);
  private readonly save = inject(SaveState);

  private readonly statusRead = statusResource(() => ({}));
  private readonly chosenModel = signal(readPreference(PREFERENCE_KEYS.model));
  private readonly chosenEffort = signal(readPreference(PREFERENCE_KEYS.effort));
  private readonly list = signal<readonly AssistantExchange[]>([]);
  private readonly noticeText = signal<string | undefined>(undefined);

  /** Rapport sur lequel porte la conversation ; seulement une fois prêt, comme l'écran. */
  private readonly report = computed<FactoryReportDto | undefined>(() =>
    this.save.phase() === 'ready' ? this.save.report() : undefined,
  );

  private reportSeen: FactoryReportDto | undefined;
  private controller: AbortController | undefined;
  private nextId = 0;

  /** Statut du serveur (D-134), une fois lu ; `undefined` avant la réponse ou si la lecture a échoué. */
  readonly status = computed(() => (this.statusRead.hasValue() ? this.statusRead.value() : undefined));
  /** Le serveur a une clé API ; `undefined` tant que le statut est inconnu. */
  readonly available = computed(() => this.status()?.available);
  /** La lecture du statut a échoué : bandeau « Le serveur ne répond pas. » et {@link reloadStatus}. */
  readonly statusFailed = computed(() => this.statusRead.status() === 'error');
  /** Caractères au plus dans une question, pour le compteur ; `undefined` tant que le statut est inconnu. */
  readonly maxQuestionLength = computed(() => this.status()?.maxQuestionLength);

  /** Modèle choisi : la préférence si le statut la permet, sinon le défaut du statut ; `undefined` avant le statut. */
  readonly model = computed(() => {
    const status = this.status();
    const chosen = this.chosenModel();
    return status && (status.models.some(({ id }) => id === chosen) ? chosen : status.defaultModel);
  });
  /** Effort choisi, sur le même principe que {@link model}. */
  readonly effort = computed(() => {
    const status = this.status();
    const chosen = this.chosenEffort();
    return status && (chosen !== undefined && status.efforts.includes(chosen) ? chosen : status.defaultEffort);
  });

  /** La conversation, du plus ancien au plus récent échange. */
  readonly exchanges = this.list.asReadonly();
  /** Ligne d'information (D-136) ; effacée à la prochaine question, au réessai ou à « Nouvelle conversation ». */
  readonly notice = this.noticeText.asReadonly();
  /** Une réponse est en cours. */
  readonly streaming = computed(() => this.list().at(-1)?.state === 'streaming');
  /** La conversation a atteint `maxExchanges` échanges envoyés en historique (finis ou interrompus) : plus de saisie, seulement « Nouvelle conversation » (D-133). */
  readonly limitReached = computed(() => {
    const max = this.status()?.maxExchanges;
    return max !== undefined && this.list().filter(({ state }) => state === 'done' || state === 'interrupted').length >= max;
  });
  /** On peut poser une question : clé présente, rapport prêt, rien en cours, limite non atteinte. */
  readonly canAsk = computed(
    () => this.available() === true && this.report() !== undefined && !this.streaming() && !this.limitReached(),
  );
  /**
   * « Réessayer » est possible : le dernier échange a échoué avec une erreur qui le permet, la clé et le rapport sont
   * là. La limite d'échanges ne compte pas : l'échange en erreur est remplacé.
   */
  readonly canRetry = computed(() => {
    const last = this.list().at(-1);
    return (
      last?.state !== 'streaming' &&
      last?.problem?.retryable === true &&
      this.available() === true &&
      this.report() !== undefined
    );
  });

  /** Résumé de l'en-tête replié (D-136). */
  readonly summary = computed(() => {
    if (this.available() === false) {
      return 'Indisponible : aucune clé API';
    }
    if (this.statusFailed()) {
      return 'Indisponible : le serveur ne répond pas';
    }
    if (this.streaming()) {
      return 'Réponse en cours…';
    }
    const count = this.list().length;
    if (count === 0) {
      return 'Posez une question sur votre usine';
    }
    const model = [...this.list()].reverse().find(exchange => exchange.model)?.model ?? this.model();
    return `${count} échange${count > 1 ? 's' : ''}` + (model ? ` · ${this.modelName(model)}` : '');
  });

  constructor() {
    effect(() => {
      const report = this.report();
      untracked(() => this.syncReport(report));
    });
    inject(DestroyRef).onDestroy(() => this.controller?.abort());
  }

  /** Nom affiché d'un modèle (« Sonnet 5.5 ») ; son id s'il n'est pas dans la liste du statut. */
  modelName(id: string): string {
    return this.status()?.models.find(model => model.id === id)?.name ?? id;
  }

  /** Relit le statut (bouton « Réessayer » du bandeau, ou après un 503). */
  reloadStatus(): void {
    this.statusRead.reload();
  }

  /** Choisit le modèle des prochaines questions et le garde pour la prochaine visite. */
  setModel(id: string): void {
    this.chosenModel.set(id);
    writePreference(PREFERENCE_KEYS.model, id);
  }

  /** Choisit l'effort des prochaines questions et le garde pour la prochaine visite. */
  setEffort(effort: string): void {
    this.chosenEffort.set(effort);
    writePreference(PREFERENCE_KEYS.effort, effort);
  }

  /**
   * Pose une question sur le rapport courant, avec les échanges finis ou interrompus en historique. Rend `false`, sans
   * rien envoyer, si la question est vide ou si {@link canAsk} est faux : la saisie n'est alors pas à vider.
   */
  ask(question: string): boolean {
    this.syncReport(this.report());
    const text = question.trim();
    if (text === '' || !this.canAsk()) {
      return false;
    }
    this.noticeText.set(undefined);
    this.send(text);
    return true;
  }

  /** Coupe la réponse en cours : le texte reçu reste, marqué interrompu (D-136). */
  stop(): void {
    const last = this.list().at(-1);
    if (last?.state !== 'streaming') {
      return;
    }
    this.abort();
    this.patch(last.id, { state: 'interrupted', toolLabel: undefined });
  }

  /** Repose la dernière question avec l'historique d'avant ; l'échange en erreur est remplacé, pas dupliqué (D-134). */
  retry(): void {
    this.syncReport(this.report());
    const last = this.list().at(-1);
    if (!last || !this.canRetry()) {
      return;
    }
    this.list.update(list => list.slice(0, -1));
    this.noticeText.set(undefined);
    this.send(last.question);
  }

  /** « Nouvelle conversation » : arrête la réponse en cours et efface tout ; le rapport reste. */
  reset(): void {
    this.abort();
    this.list.set([]);
    this.noticeText.set(undefined);
  }

  /** Le rapport a changé ou disparu : réponse arrêtée, conversation effacée, et dite effacée si elle n'était pas vide (D-136). */
  private syncReport(report: FactoryReportDto | undefined): void {
    if (report === this.reportSeen) {
      return;
    }
    this.reportSeen = report;
    const hadConversation = this.list().length > 0;
    this.abort();
    this.list.set([]);
    // La ligne survit au passage par « lecture » (rapport absent) : seul le prochain échange, un réessai ou reset() l'efface.
    if (hadConversation) {
      this.noticeText.set(NEW_REPORT_NOTICE);
    }
  }

  private abort(): void {
    this.controller?.abort();
    this.controller = undefined;
  }

  private patch(id: number, changes: Partial<Mutable<AssistantExchange>>): void {
    this.list.update(list => list.map(exchange => (exchange.id === id ? { ...exchange, ...changes } : exchange)));
  }

  /** Ajoute l'échange et lit la réponse ; l'historique est celui des échanges déjà finis ou interrompus, en texte seul (D-133). */
  private send(question: string): void {
    const report = this.report();
    if (!report) {
      return;
    }
    const request: AssistantRequestDto = {
      report,
      history: this.list()
        .filter(({ state }) => state === 'done' || state === 'interrupted')
        .map(({ question: past, answer }) => ({ question: past, answer })),
      question,
      model: this.model(),
      effort: this.effort(),
    };
    const id = this.nextId++;
    this.list.update(list => [...list, { id, question, answer: '', state: 'streaming' }]);
    const controller = new AbortController();
    this.controller = controller;
    void this.read(id, request, controller);
  }

  private async read(id: number, request: AssistantRequestDto, controller: AbortController): Promise<void> {
    try {
      for await (const event of this.stream.send(request, controller.signal)) {
        if (controller.signal.aborted) {
          return;
        }
        this.apply(id, event);
      }
    } catch (error) {
      if (!controller.signal.aborted) {
        this.fail(id, error);
      }
    } finally {
      if (this.controller === controller) {
        this.controller = undefined;
      }
    }
  }

  private apply(id: number, event: AssistantStreamEvent): void {
    switch (event.event) {
      case 'text':
        this.list.update(list =>
          list.map(exchange =>
            exchange.id === id ? { ...exchange, answer: exchange.answer + event.data.delta, toolLabel: undefined } : exchange,
          ),
        );
        break;
      case 'tool':
        this.patch(id, { toolLabel: event.data.label });
        break;
      case 'done':
        this.patch(id, {
          state: 'done',
          toolLabel: undefined,
          usage: event.data.usage,
          model: event.data.model,
          toolCalls: event.data.toolCalls,
          stop: event.data.stop,
          problem: event.data.stop === 'REFUSAL' ? problem('refusal', MESSAGES.refusal, false) : undefined,
        });
        break;
      case 'error':
        this.interrupt(id, problemOfEvent(event.data), event.data.usage ?? undefined);
        break;
      case 'interrupted':
        this.interrupt(id, problem('unreachable', MESSAGES.noAnswer, true));
        break;
    }
  }

  /** Fin sur une erreur : le texte déjà reçu reste (« interrompue ») ; sans texte, c'est une erreur seule. */
  private interrupt(id: number, cause: AssistantProblem, usage?: AssistantUsageDto): void {
    const answer = this.list().find(exchange => exchange.id === id)?.answer ?? '';
    this.patch(id, { state: answer === '' ? 'error' : 'interrupted', toolLabel: undefined, usage, problem: cause });
  }

  /** Échec avant le flux. Un 503 veut dire « plus de clé » : le statut est relu, et le panneau passe en mode sans clé. */
  private fail(id: number, error: unknown): void {
    if (error instanceof AssistantRequestError && error.status === 503) {
      this.reloadStatus();
      this.interrupt(id, problem('unavailable', error.problem?.detail ?? MESSAGES.unavailable, false));
      return;
    }
    this.interrupt(id, problemOfRequest(error));
  }
}
