import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { vi } from 'vitest';

import { provideApi } from '../../api/api.config';
import type {
  AssistantDoneEvent,
  AssistantErrorEvent,
  AssistantRequestDto,
  AssistantStatusDto,
  FactoryReportDto,
} from '../../api/generated';
import { SaveState } from '../../shared/savegame/save-state';
import { type FakeSaveState, fakeSaveState } from '../test-helpers';
import { AssistantRequestError, AssistantStream, type AssistantStreamEvent } from './assistant-stream';
import { AssistantState, NEW_REPORT_NOTICE } from './assistant-state';

const STATUS: AssistantStatusDto = {
  available: true,
  defaultModel: 'claude-sonnet-5-5',
  defaultEffort: 'medium',
  models: [
    { id: 'claude-sonnet-5-5', name: 'Sonnet 5.5' },
    { id: 'claude-haiku-5-5', name: 'Haiku 5.5' },
  ],
  efforts: ['low', 'medium', 'high'],
  maxExchanges: 3,
  maxQuestionLength: 2000,
};

const REPORT = { marker: 'rapport' } as unknown as FactoryReportDto;
const OTHER_REPORT = { marker: 'autre rapport' } as unknown as FactoryReportDto;

const USAGE = { input: 10, cacheRead: 5, cacheWrite: 2, output: 7 };
const DONE: AssistantDoneEvent = { model: 'claude-sonnet-5-5', usage: USAGE, toolCalls: 2, stop: 'END' };
const ERROR: AssistantErrorEvent = {
  type: '/problems/assistant-overloaded',
  title: 'Surcharge',
  detail: 'Le service est surchargé. Réessayez dans un instant.',
  retryAfter: null,
  retryable: true,
  usage: USAGE,
};

/** Un appel au flux doublé : le test décide des événements, de la fin et de l'échec. */
class FakeCall {
  private readonly items: ({ event: AssistantStreamEvent } | { error: unknown } | { end: true })[] = [];
  private wake: (() => void) | undefined;

  constructor(
    readonly request: AssistantRequestDto,
    readonly signal: AbortSignal | undefined,
  ) {
    signal?.addEventListener('abort', () => this.push({ end: true }));
  }

  emit(event: AssistantStreamEvent): void {
    this.push({ event });
  }

  end(): void {
    this.push({ end: true });
  }

  fail(error: unknown): void {
    this.push({ error });
  }

  async *iterate(): AsyncGenerator<AssistantStreamEvent, void, void> {
    for (;;) {
      while (this.items.length === 0) {
        await new Promise<void>(resolve => (this.wake = resolve));
      }
      const item = this.items.shift()!;
      if ('error' in item) {
        throw item.error;
      }
      if ('end' in item) {
        return;
      }
      yield item.event;
    }
  }

  private push(item: (typeof this.items)[number]): void {
    this.items.push(item);
    this.wake?.();
  }
}

describe('AssistantState', () => {
  let http: HttpTestingController;
  let save: FakeSaveState;
  let state: AssistantState;
  let calls: FakeCall[];

  /** Laisse les promesses, les effets et les requêtes en attente se résoudre. */
  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const answerStatus = async (status: Partial<AssistantStatusDto> = {}) => {
    http.expectOne('/api/assistant').flush({ ...STATUS, ...status });
    await settle();
  };

  const showReport = async (report: FactoryReportDto = REPORT) => {
    save.phase.set('ready');
    save.report.set(report);
    await settle();
  };

  const last = () => calls[calls.length - 1];
  const ask = async (question = 'Combien de fer ?') => {
    const sent = state.ask(question);
    await settle();
    return sent;
  };
  const emit = async (...events: AssistantStreamEvent[]) => {
    events.forEach(event => last().emit(event));
    await settle();
  };
  const text = (delta: string): AssistantStreamEvent => ({ event: 'text', data: { delta } });
  const done = (data: AssistantDoneEvent = DONE): AssistantStreamEvent => ({ event: 'done', data });
  const lastExchange = () => state.exchanges()[state.exchanges().length - 1];

  /** Une question posée et menée à son terme par `done`. */
  const askAndFinish = async (question: string, answer: string) => {
    await ask(question);
    await emit(text(answer), done());
  };

  beforeEach(() => {
    localStorage.clear();
    calls = [];
    save = fakeSaveState();
    TestBed.configureTestingModule({
      providers: [
        provideApi(),
        provideHttpClientTesting(),
        { provide: SaveState, useValue: save },
        {
          provide: AssistantStream,
          useValue: {
            send: (request: AssistantRequestDto, signal?: AbortSignal) => {
              const call = new FakeCall(request, signal);
              calls.push(call);
              return call.iterate();
            },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.restoreAllMocks());

  /** Crée l'état : après les préférences qu'il lit à sa création. */
  const create = async () => {
    state = TestBed.inject(AssistantState);
    await settle();
  };

  /** Un état prêt à répondre : statut lu, rapport affiché. */
  const ready = async (status: Partial<AssistantStatusDto> = {}) => {
    await create();
    await answerStatus(status);
    await showReport();
  };

  describe('statut et préférences', () => {
    it('lit le statut au démarrage et prend le modèle et l’effort par défaut', async () => {
      await create();
      expect(state.status()).toBeUndefined();
      expect(state.model()).toBeUndefined();

      await answerStatus();

      expect(state.available()).toBe(true);
      expect(state.maxQuestionLength()).toBe(2000);
      expect(state.model()).toBe('claude-sonnet-5-5');
      expect(state.effort()).toBe('medium');
      expect(state.modelName('claude-haiku-5-5')).toBe('Haiku 5.5');
      expect(state.modelName('inconnu')).toBe('inconnu');
    });

    it('reprend les préférences gardées dans localStorage', async () => {
      localStorage.setItem('copilot.assistant.model', 'claude-haiku-5-5');
      localStorage.setItem('copilot.assistant.effort', 'high');
      await create();
      await answerStatus();

      expect(state.model()).toBe('claude-haiku-5-5');
      expect(state.effort()).toBe('high');
    });

    it('revient aux défauts du statut quand une préférence n’est plus dans ses listes', async () => {
      localStorage.setItem('copilot.assistant.model', 'claude-ancien');
      localStorage.setItem('copilot.assistant.effort', 'extreme');
      await create();
      await answerStatus();

      expect(state.model()).toBe('claude-sonnet-5-5');
      expect(state.effort()).toBe('medium');
    });

    it('garde le choix du modèle et de l’effort dans localStorage', async () => {
      await create();
      await answerStatus();

      state.setModel('claude-haiku-5-5');
      state.setEffort('low');

      expect(state.model()).toBe('claude-haiku-5-5');
      expect(state.effort()).toBe('low');
      expect(localStorage.getItem('copilot.assistant.model')).toBe('claude-haiku-5-5');
      expect(localStorage.getItem('copilot.assistant.effort')).toBe('low');
    });

    it('fonctionne quand localStorage lève à la lecture et à l’écriture', async () => {
      vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
        throw new DOMException('bloqué', 'SecurityError');
      });
      vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
        throw new DOMException('plein', 'QuotaExceededError');
      });
      await create();
      await answerStatus();

      expect(state.model()).toBe('claude-sonnet-5-5');
      expect(() => state.setModel('claude-haiku-5-5')).not.toThrow();
      expect(state.model()).toBe('claude-haiku-5-5');
    });

    it('signale un statut illisible et le relit à la demande', async () => {
      await create();
      http.expectOne('/api/assistant').flush(null, { status: 500, statusText: 'Erreur' });
      await settle();

      expect(state.statusFailed()).toBe(true);
      expect(state.available()).toBeUndefined();
      expect(state.summary()).toBe('Indisponible : le serveur ne répond pas');

      state.reloadStatus();
      await settle();
      await answerStatus();

      expect(state.statusFailed()).toBe(false);
      expect(state.available()).toBe(true);
    });

    it('ne laisse rien demander sans clé API', async () => {
      await create();
      await answerStatus({ available: false });
      await showReport();

      expect(state.summary()).toBe('Indisponible : aucune clé API');
      expect(await ask()).toBe(false);
      expect(calls).toHaveLength(0);
    });
  });

  describe('poser une question', () => {
    beforeEach(() => ready());

    it('ajoute un échange en cours et envoie le rapport, le modèle, l’effort et un historique vide', async () => {
      state.setModel('claude-haiku-5-5');

      expect(await ask('  Combien de fer ?  ')).toBe(true);

      expect(state.streaming()).toBe(true);
      expect(state.exchanges()).toEqual([
        expect.objectContaining({ question: 'Combien de fer ?', answer: '', state: 'streaming' }),
      ]);
      expect(calls).toHaveLength(1);
      expect(last().request).toEqual({
        report: REPORT,
        history: [],
        question: 'Combien de fer ?',
        model: 'claude-haiku-5-5',
        effort: 'medium',
      });
    });

    it('refuse une question vide, sans rien envoyer', async () => {
      expect(await ask('   ')).toBe(false);

      expect(calls).toHaveLength(0);
      expect(state.exchanges()).toEqual([]);
    });

    it('refuse une question sans rapport prêt', async () => {
      save.phase.set('computing');
      await settle();

      expect(await ask()).toBe(false);
      expect(calls).toHaveLength(0);
    });

    it('refuse une deuxième question pendant la réponse', async () => {
      await ask();

      expect(state.canAsk()).toBe(false);
      expect(await ask('Et le cuivre ?')).toBe(false);
      expect(calls).toHaveLength(1);
    });

    it('accumule le texte, montre l’outil en cours jusqu’à la reprise du texte, puis garde le coût', async () => {
      await ask();

      await emit(text('Vous '));
      await emit({ event: 'tool', data: { name: 'plan_production', label: 'Calcul d’un plan…' } });
      expect(lastExchange().answer).toBe('Vous ');
      expect(lastExchange().toolLabel).toBe('Calcul d’un plan…');

      await emit(text('avez 30 fer.'));
      expect(lastExchange().answer).toBe('Vous avez 30 fer.');
      expect(lastExchange().toolLabel).toBeUndefined();

      await emit(done());
      expect(lastExchange()).toEqual(
        expect.objectContaining({
          state: 'done',
          usage: USAGE,
          model: 'claude-sonnet-5-5',
          toolCalls: 2,
          stop: 'END',
          problem: undefined,
        }),
      );
      expect(state.streaming()).toBe(false);
      expect(state.canAsk()).toBe(true);
    });

    it('marque une réponse coupée par la limite de tokens sans en faire une erreur', async () => {
      await ask();
      await emit(text('Début'), done({ ...DONE, stop: 'MAX_TOKENS' }));

      expect(lastExchange()).toEqual(expect.objectContaining({ state: 'done', stop: 'MAX_TOKENS', problem: undefined }));
    });

    it('rend un refus du modèle en message, sans réessai possible', async () => {
      await ask();
      await emit(done({ ...DONE, stop: 'REFUSAL' }));

      expect(lastExchange().stop).toBe('REFUSAL');
      expect(lastExchange().problem).toEqual(
        expect.objectContaining({
          kind: 'refusal',
          message: "L'assistant n'a pas pu répondre à cette question.",
          retryable: false,
        }),
      );
      expect(state.canRetry()).toBe(false);
    });

    it('envoie en historique les échanges finis et interrompus en texte seul, pas ceux en erreur', async () => {
      await askAndFinish('Q1', 'R1');
      await ask('Q2');
      await emit(text('R2 partielle'));
      state.stop();
      await ask('Q3');
      last().fail(new AssistantRequestError('network'));
      await settle();
      expect(lastExchange().state).toBe('error');

      state.retry();
      await settle();

      expect(calls).toHaveLength(4);
      expect(last().request.question).toBe('Q3');
      expect(last().request.history).toEqual([
        { question: 'Q1', answer: 'R1' },
        { question: 'Q2', answer: 'R2 partielle' },
      ]);
    });

    it('désactive la saisie à la limite d’échanges, sans appeler le serveur', async () => {
      await askAndFinish('Q1', 'R1');
      await askAndFinish('Q2', 'R2');
      expect(state.limitReached()).toBe(false);
      await askAndFinish('Q3', 'R3');

      expect(state.limitReached()).toBe(true);
      expect(state.canAsk()).toBe(false);
      expect(await ask('Q4')).toBe(false);
      expect(calls).toHaveLength(3);

      state.reset();
      expect(state.limitReached()).toBe(false);
      expect(await ask('Q5')).toBe(true);
    });
  });

  describe('limite d’échanges', () => {
    beforeEach(() => ready());

    it('ne compte que les échanges finis ou interrompus, ni la réponse en cours ni une erreur', async () => {
      await askAndFinish('Q1', 'R1');
      await askAndFinish('Q2', 'R2');
      await ask('Q3');
      expect(state.exchanges()).toHaveLength(3);
      expect(state.limitReached()).toBe(false);

      await emit({ event: 'interrupted' });
      expect(lastExchange().state).toBe('error');
      expect(state.limitReached()).toBe(false);

      state.retry();
      await settle();
      await emit(text('R3'), done());
      expect(state.limitReached()).toBe(true);
    });
  });

  describe('arrêt et nouvelle conversation', () => {
    beforeEach(() => ready());

    it('arrête la réponse en cours en gardant le texte reçu, marqué interrompu', async () => {
      await ask();
      await emit(text('Début'));

      state.stop();
      await settle();

      expect(last().signal?.aborted).toBe(true);
      expect(lastExchange()).toEqual(expect.objectContaining({ state: 'interrupted', answer: 'Début' }));
      expect(lastExchange().problem).toBeUndefined();
      expect(state.canRetry()).toBe(false);
      expect(state.canAsk()).toBe(true);
    });

    it('ignore ce que le flux livre encore après l’arrêt', async () => {
      await ask();
      await emit(text('Début'));
      state.stop();

      last().emit(text(' suite'));
      last().emit(done());
      await settle();

      expect(lastExchange()).toEqual(expect.objectContaining({ state: 'interrupted', answer: 'Début' }));
    });

    it('ne fait rien à l’arrêt quand aucune réponse n’est en cours', async () => {
      await askAndFinish('Q1', 'R1');

      state.stop();

      expect(lastExchange().state).toBe('done');
    });

    it('efface la conversation, arrête la réponse en cours et garde le rapport', async () => {
      await ask();
      await emit(text('Début'));

      state.reset();
      await settle();

      expect(last().signal?.aborted).toBe(true);
      expect(state.exchanges()).toEqual([]);
      expect(state.notice()).toBeUndefined();
      expect(state.canAsk()).toBe(true);
    });
  });

  describe('nouveau rapport', () => {
    beforeEach(() => ready());

    it('efface la conversation, arrête la réponse en cours et le dit', async () => {
      await ask();
      await emit(text('Début'));

      await showReport(OTHER_REPORT);

      expect(last().signal?.aborted).toBe(true);
      expect(state.exchanges()).toEqual([]);
      expect(state.notice()).toBe(NEW_REPORT_NOTICE);
      expect(NEW_REPORT_NOTICE).toBe('Nouvelle sauvegarde : la conversation précédente a été effacée.');
    });

    it('efface aussi la conversation quand la sauvegarde est retirée', async () => {
      await askAndFinish('Q1', 'R1');

      save.phase.set('idle');
      save.report.set(undefined);
      await settle();

      expect(state.exchanges()).toEqual([]);
      expect(state.notice()).toBe(NEW_REPORT_NOTICE);
      expect(state.canAsk()).toBe(false);
    });

    it('garde la ligne d’information quand le rapport repasse par la lecture avant le nouveau', async () => {
      await askAndFinish('Q1', 'R1');

      save.phase.set('reading');
      save.report.set(undefined);
      await settle();
      await showReport(OTHER_REPORT);

      expect(state.exchanges()).toEqual([]);
      expect(state.notice()).toBe(NEW_REPORT_NOTICE);
    });

    it('ne dit rien quand la conversation était vide', async () => {
      await showReport(OTHER_REPORT);

      expect(state.notice()).toBeUndefined();
    });

    it('envoie le nouveau rapport avec un historique vide à la question suivante, et retire la ligne', async () => {
      await askAndFinish('Q1', 'R1');
      await showReport(OTHER_REPORT);

      await ask('Q2');

      expect(last().request.report).toBe(OTHER_REPORT);
      expect(last().request.history).toEqual([]);
      expect(state.notice()).toBeUndefined();
    });

    it('ne laisse pas une réponse tardive de l’ancien rapport entrer dans la nouvelle conversation', async () => {
      await ask('Q1');
      const stale = last();
      await showReport(OTHER_REPORT);
      await ask('Q2');

      stale.emit(text('réponse tardive'));
      await settle();

      expect(state.exchanges()).toEqual([expect.objectContaining({ question: 'Q2', answer: '' })]);
    });

    it('pose la question sur le nouveau rapport même si l’effet n’a pas encore tourné', async () => {
      await askAndFinish('Q1', 'R1');
      save.report.set(OTHER_REPORT);

      expect(state.ask('Q2')).toBe(true);

      expect(last().request.report).toBe(OTHER_REPORT);
      expect(last().request.history).toEqual([]);
    });
  });

  describe('erreurs avant le flux', () => {
    beforeEach(() => ready());

    const failWith = async (status: number, type: string | undefined, extra: object = {}) => {
      await ask('Q1');
      last().fail(new AssistantRequestError('http', status, type ? { type, status, ...extra } : undefined));
      await settle();
      return lastExchange();
    };

    it('montre le detail et les erreurs de champ d’une requête invalide, sans réessai', async () => {
      const fieldErrors = [{ field: 'question', message: 'trop longue' }];

      const exchange = await failWith(400, '/problems/invalid-request', {
        detail: 'La requête est invalide.',
        errors: fieldErrors,
      });

      expect(exchange.state).toBe('error');
      expect(exchange.problem).toEqual({
        kind: 'invalid-request',
        message: 'La requête est invalide.',
        retryable: false,
        fieldErrors,
      });
    });

    it('dit « Conversation trop longue. » sans réessai', async () => {
      const exchange = await failWith(400, '/problems/conversation-too-long', { detail: 'Au-delà de 20.' });

      expect(exchange.problem).toEqual(
        expect.objectContaining({ kind: 'conversation-too-long', message: 'Conversation trop longue.', retryable: false }),
      );
    });

    it('montre le detail d’un corps trop gros, sans réessai', async () => {
      const exchange = await failWith(413, '/problems/payload-too-large', { detail: 'Plus de 16 Mo.' });

      expect(exchange.problem).toEqual(
        expect.objectContaining({ kind: 'too-large', message: 'Plus de 16 Mo.', retryable: false }),
      );
    });

    it('montre le detail d’un assistant occupé, avec réessai', async () => {
      const exchange = await failWith(429, '/problems/assistant-busy', { detail: 'Trop de questions à la fois.' });

      expect(exchange.problem).toEqual(
        expect.objectContaining({ kind: 'busy', message: 'Trop de questions à la fois.', retryable: true }),
      );
      expect(state.canRetry()).toBe(true);
    });

    it('relit le statut sur un 503, qui bascule en mode sans clé', async () => {
      const exchange = await failWith(503, '/problems/assistant-unavailable', { detail: 'Aucune clé API.' });

      expect(exchange.problem).toEqual(expect.objectContaining({ kind: 'unavailable', retryable: false }));
      await answerStatus({ available: false });
      expect(state.available()).toBe(false);
      expect(state.summary()).toBe('Indisponible : aucune clé API');
    });

    it.each([500, 502, 504])('dit « Le serveur ne répond pas. » avec réessai sur un %i', async status => {
      const exchange = await failWith(status, undefined);

      expect(exchange.problem).toEqual(
        expect.objectContaining({ kind: 'unreachable', message: 'Le serveur ne répond pas.', retryable: true }),
      );
    });

    it('dit « Le serveur ne répond pas. » avec réessai quand le réseau échoue', async () => {
      await ask('Q1');
      last().fail(new AssistantRequestError('network'));
      await settle();

      expect(lastExchange().state).toBe('error');
      expect(lastExchange().problem).toEqual(
        expect.objectContaining({ kind: 'unreachable', message: 'Le serveur ne répond pas.', retryable: true }),
      );
    });

    it('donne un message de repli à un refus 4xx sans corps lisible', async () => {
      const exchange = await failWith(415, undefined);

      expect(exchange.problem).toEqual(
        expect.objectContaining({ kind: 'invalid-request', message: 'Requête refusée par le serveur.', retryable: false }),
      );
    });
  });

  describe('erreurs pendant le flux', () => {
    beforeEach(() => ready());

    it('garde le texte reçu, marque la réponse interrompue et montre le detail avec le coût consommé', async () => {
      await ask();
      await emit(text('Début'), { event: 'error', data: { ...ERROR, retryAfter: 12 } });

      expect(lastExchange()).toEqual(
        expect.objectContaining({
          state: 'interrupted',
          answer: 'Début',
          usage: USAGE,
          problem: { kind: 'stream', message: ERROR.detail, retryable: true, retryAfter: 12, fieldErrors: [] },
        }),
      );
      expect(state.canRetry()).toBe(true);
    });

    it('rend une erreur seule quand rien n’a été reçu, sans coût quand il n’y en a pas', async () => {
      await ask();
      await emit({ event: 'error', data: { ...ERROR, retryable: false, usage: null as unknown as AssistantErrorEvent['usage'] } });

      expect(lastExchange().state).toBe('error');
      expect(lastExchange().usage).toBeUndefined();
      expect(lastExchange().problem?.retryAfter).toBeUndefined();
      expect(state.canRetry()).toBe(false);
    });

    it('dit « Le service ne répond pas. » quand le flux finit sans done ni error', async () => {
      await ask();
      await emit(text('Début'), { event: 'interrupted' });

      expect(lastExchange()).toEqual(expect.objectContaining({ state: 'interrupted', answer: 'Début' }));
      expect(lastExchange().problem).toEqual(
        expect.objectContaining({ kind: 'unreachable', message: 'Le service ne répond pas.', retryable: true }),
      );
    });

    it('remplace l’échange en erreur au réessai, avec la même question et l’historique d’avant', async () => {
      await askAndFinish('Q1', 'R1');
      await ask('Q2');
      await emit(text('Début'), { event: 'error', data: ERROR });

      state.retry();
      await settle();

      expect(state.exchanges().map(exchange => exchange.question)).toEqual(['Q1', 'Q2']);
      expect(lastExchange()).toEqual(expect.objectContaining({ state: 'streaming', answer: '' }));
      expect(lastExchange().problem).toBeUndefined();
      expect(last().request.question).toBe('Q2');
      expect(last().request.history).toEqual([{ question: 'Q1', answer: 'R1' }]);
    });

    it('ne réessaie rien quand la dernière réponse est finie ou sans réessai possible', async () => {
      await askAndFinish('Q1', 'R1');
      state.retry();
      await settle();

      expect(calls).toHaveLength(1);
      expect(state.exchanges()).toHaveLength(1);
    });
  });

  describe('résumé de l’en-tête', () => {
    it('suit la conversation : vide, en cours, puis nombre d’échanges et nom du modèle', async () => {
      await ready();
      expect(state.summary()).toBe('Posez une question sur votre usine');

      await ask();
      expect(state.summary()).toBe('Réponse en cours…');

      await emit(text('R1'), done());
      expect(state.summary()).toBe('1 échange · Sonnet 5.5');

      await askAndFinish('Q2', 'R2');
      expect(state.summary()).toBe('2 échanges · Sonnet 5.5');
    });

    it('affiche le modèle du dernier échange qui a répondu, pas celui choisi depuis', async () => {
      await ready();
      await ask();
      await emit(text('R1'), done());
      state.setModel('claude-haiku-5-5');

      expect(state.summary()).toBe('1 échange · Sonnet 5.5');
    });

    it('retombe sur le modèle choisi tant qu’aucun échange n’a répondu', async () => {
      await ready();
      state.setModel('claude-haiku-5-5');
      await ask();
      await emit(text('R1'));
      state.stop();

      expect(state.summary()).toBe('1 échange · Haiku 5.5');
    });
  });
});
