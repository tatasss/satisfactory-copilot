import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import type { AssistantRequestDto } from '../../api/generated';
import {
  ASSISTANT_FETCH,
  AssistantRequestError,
  AssistantStream,
  type AssistantStreamEvent,
} from './assistant-stream';

const REQUEST: AssistantRequestDto = {
  question: 'Que faire du fer ?',
  history: [{ question: 'Bonjour', answer: 'Salut' }],
  report: { marker: 'rapport' } as unknown as AssistantRequestDto['report'],
  model: 'claude-sonnet-5-5',
  effort: 'medium',
};

const USAGE = { input: 10, cacheRead: 5, cacheWrite: 2, output: 7 };
const DONE = { model: 'claude-sonnet-5-5', usage: USAGE, toolCalls: 1, stop: 'END' };

const sse = (event: string, data: unknown) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;

const encoder = new TextEncoder();

/** Flux d'octets qui livre les paquets donnés, puis se ferme. */
function streamOf(chunks: (string | Uint8Array)[]): ReadableStream<Uint8Array> {
  return new ReadableStream({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(typeof chunk === 'string' ? encoder.encode(chunk) : chunk);
      }
      controller.close();
    },
  });
}

const eventStream = (body: ReadableStream<Uint8Array>, status = 200, contentType = 'text/event-stream') =>
  new Response(body, { status, headers: { 'Content-Type': contentType } });

const problem = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/problem+json' } });

describe('AssistantStream', () => {
  let fetchMock: ReturnType<typeof vi.fn<typeof fetch>>;

  const collect = async (signal?: AbortSignal): Promise<AssistantStreamEvent[]> => {
    const events: AssistantStreamEvent[] = [];
    for await (const event of TestBed.inject(AssistantStream).send(REQUEST, signal)) {
      events.push(event);
    }
    return events;
  };

  const answerWith = (...chunks: (string | Uint8Array)[]) => fetchMock.mockResolvedValue(eventStream(streamOf(chunks)));

  beforeEach(() => {
    fetchMock = vi.fn<typeof fetch>();
    TestBed.configureTestingModule({ providers: [{ provide: ASSISTANT_FETCH, useValue: fetchMock }] });
  });

  describe('requete', () => {
    it('poste la requête en json en demandant un flux d’événements', async () => {
      answerWith(sse('done', DONE));
      const controller = new AbortController();

      await collect(controller.signal);

      expect(fetchMock).toHaveBeenCalledOnce();
      const [url, init] = fetchMock.mock.calls[0];
      expect(url).toBe('/api/assistant/messages');
      expect(init?.method).toBe('POST');
      expect(new Headers(init?.headers).get('Content-Type')).toBe('application/json');
      expect(new Headers(init?.headers).get('Accept')).toBe('text/event-stream');
      expect(JSON.parse(init?.body as string)).toEqual(JSON.parse(JSON.stringify(REQUEST)));
      expect(init?.signal).toBe(controller.signal);
    });
  });

  describe('evenements', () => {
    it('rend chaque type d’événement dans l’ordre et s’arrête au done', async () => {
      answerWith(
        sse('text', { delta: 'Bon' }),
        sse('tool', { name: 'plan_production', label: 'Calcul d un plan…' }),
        sse('text', { delta: 'jour' }),
        sse('done', DONE),
        sse('text', { delta: 'jamais lu' }),
      );

      expect(await collect()).toEqual([
        { event: 'text', data: { delta: 'Bon' } },
        { event: 'tool', data: { name: 'plan_production', label: 'Calcul d un plan…' } },
        { event: 'text', data: { delta: 'jour' } },
        { event: 'done', data: DONE },
      ]);
    });

    it('rend l’événement error avec ses champs et s’arrête', async () => {
      const error = {
        type: '/problems/assistant-overloaded',
        title: 'Surcharge',
        detail: 'Le service est surchargé. Réessayez dans un instant.',
        retryAfter: null,
        retryable: true,
        usage: null,
      };
      answerWith(sse('text', { delta: 'Début' }), sse('error', error), sse('done', DONE));

      expect(await collect()).toEqual([
        { event: 'text', data: { delta: 'Début' } },
        { event: 'error', data: error },
      ]);
    });

    it('ignore les commentaires du signal d’activité', async () => {
      answerWith(': \n\n', sse('text', { delta: 'a' }), ': vivant\n', ':\n\n', sse('done', DONE));

      expect(await collect()).toEqual([
        { event: 'text', data: { delta: 'a' } },
        { event: 'done', data: DONE },
      ]);
    });

    it('accepte les fins de ligne crlf', async () => {
      answerWith(
        'event: text\r\ndata: {"delta":"a"}\r\n\r\n',
        `event: done\r\ndata: ${JSON.stringify(DONE)}\r\n\r\n`,
      );

      expect(await collect()).toEqual([
        { event: 'text', data: { delta: 'a' } },
        { event: 'done', data: DONE },
      ]);
    });

    it('assemble plusieurs lignes data avec un saut de ligne', async () => {
      answerWith('event: text\ndata: {"delta":\ndata: "a"}\n\n', sse('done', DONE));

      expect((await collect())[0]).toEqual({ event: 'text', data: { delta: 'a' } });
    });

    it('accepte data sans espace après les deux points et ignore les champs inconnus', async () => {
      answerWith('id: 7\nretry: 10\nevent:text\ndata:{"delta":"a"}\n\n', sse('done', DONE));

      expect((await collect())[0]).toEqual({ event: 'text', data: { delta: 'a' } });
    });

    it('ignore un événement inconnu ou dont le json est invalide', async () => {
      answerWith(
        sse('inconnu', { x: 1 }),
        'event: text\ndata: pas du json\n\n',
        'data: {"delta":"sans nom"}\n\n',
        sse('text', { delta: 'ok' }),
        sse('done', DONE),
      );

      expect(await collect()).toEqual([
        { event: 'text', data: { delta: 'ok' } },
        { event: 'done', data: DONE },
      ]);
    });
  });

  describe('paquets', () => {
    const payload =
      sse('text', { delta: 'é€ à' }) + ': vivant\r\n' + sse('text', { delta: 'suite' }) + sse('done', DONE);

    it('recompose les événements coupés en plein milieu entre deux paquets', async () => {
      const cut = payload.indexOf('"delta"') + 4;
      answerWith(payload.slice(0, cut), payload.slice(cut));

      expect((await collect()).map(event => event.event)).toEqual(['text', 'text', 'done']);
    });

    it('recompose les événements livrés octet par octet, dont un caractère utf-8 coupé', async () => {
      const bytes = encoder.encode(payload);
      answerWith(...Array.from(bytes, byte => new Uint8Array([byte])));

      const events = await collect();

      expect(events.map(event => event.event)).toEqual(['text', 'text', 'done']);
      expect(events[0]).toEqual({ event: 'text', data: { delta: 'é€ à' } });
    });

    it('ne coupe pas un crlf à cheval sur deux paquets', async () => {
      const text = `event: text\r\ndata: {"delta":"a"}\r\n\r\nevent: done\r\ndata: ${JSON.stringify(DONE)}\r\n\r\n`;
      const cut = text.indexOf('\r\n\r\n') + 3; // entre le \r et le \n de la ligne vide
      answerWith(text.slice(0, cut), text.slice(cut));

      expect((await collect()).map(event => event.event)).toEqual(['text', 'done']);
    });
  });

  describe('fin du flux', () => {
    it('signale une interruption quand le flux se ferme sans done ni error', async () => {
      answerWith(sse('text', { delta: 'Début' }));

      expect(await collect()).toEqual([{ event: 'text', data: { delta: 'Début' } }, { event: 'interrupted' }]);
    });

    it('signale une interruption quand le dernier événement est coupé', async () => {
      answerWith(sse('text', { delta: 'a' }), `event: done\ndata: ${JSON.stringify(DONE)}\n`);

      expect(await collect()).toEqual([{ event: 'text', data: { delta: 'a' } }, { event: 'interrupted' }]);
    });

    it('signale une interruption quand la lecture échoue en cours de flux', async () => {
      let reads = 0;
      const body = new ReadableStream<Uint8Array>({
        pull(controller) {
          // Un flux en erreur jette ses paquets en attente : l'erreur ne vient qu'à la lecture suivante.
          if (reads++ === 0) {
            controller.enqueue(encoder.encode(sse('text', { delta: 'a' })));
          } else {
            controller.error(new TypeError('network error'));
          }
        },
      });
      fetchMock.mockResolvedValue(eventStream(body));

      expect(await collect()).toEqual([{ event: 'text', data: { delta: 'a' } }, { event: 'interrupted' }]);
    });

    it('signale une interruption pour une réponse sans flux d’événements', async () => {
      fetchMock.mockResolvedValue(new Response('<html></html>', { status: 200, headers: { 'Content-Type': 'text/html' } }));

      expect(await collect()).toEqual([{ event: 'interrupted' }]);
    });
  });

  describe('erreurs avant le flux', () => {
    const failure = async (): Promise<AssistantRequestError> => {
      try {
        await collect();
      } catch (error) {
        return error as AssistantRequestError;
      }
      throw new Error('aucune erreur levée');
    };

    it('lève le problème d’une requête invalide avec ses erreurs de champ', async () => {
      const body = {
        type: '/problems/invalid-request',
        title: 'Requête invalide',
        status: 400,
        detail: 'La question est vide.',
        errors: [{ field: 'question', message: 'ne doit pas être vide' }],
      };
      fetchMock.mockResolvedValue(problem(400, body));

      const error = await failure();

      expect(error).toBeInstanceOf(AssistantRequestError);
      expect(error.kind).toBe('http');
      expect(error.status).toBe(400);
      expect(error.problem).toEqual(body);
    });

    it.each([
      [400, '/problems/conversation-too-long'],
      [413, '/problems/payload-too-large'],
      [429, '/problems/assistant-busy'],
      [503, '/problems/assistant-unavailable'],
    ])('lève le statut %i et le type du problème %s', async (status, type) => {
      fetchMock.mockResolvedValue(problem(status, { type, title: 't', status, detail: 'Détail.' }));

      const error = await failure();

      expect(error.kind).toBe('http');
      expect(error.status).toBe(status);
      expect(error.problem?.type).toBe(type);
      expect(error.problem?.detail).toBe('Détail.');
    });

    it('lève une erreur sans problème quand le corps n’est pas du json', async () => {
      fetchMock.mockResolvedValue(new Response('<html>Bad Gateway</html>', { status: 502 }));

      const error = await failure();

      expect(error.kind).toBe('http');
      expect(error.status).toBe(502);
      expect(error.problem).toBeUndefined();
    });

    it('lève une erreur réseau quand fetch échoue', async () => {
      fetchMock.mockRejectedValue(new TypeError('Failed to fetch'));

      const error = await failure();

      expect(error.kind).toBe('network');
      expect(error.status).toBeUndefined();
      expect(error.problem).toBeUndefined();
    });
  });

  describe('arret', () => {
    it('s’arrête sans erreur quand le signal est déclenché pendant la lecture', async () => {
      const controller = new AbortController();
      fetchMock.mockImplementation(async (_url, init) =>
        eventStream(
          new ReadableStream<Uint8Array>({
            start(stream) {
              stream.enqueue(encoder.encode(sse('text', { delta: 'a' })));
              init?.signal?.addEventListener('abort', () => stream.error(new DOMException('Aborted', 'AbortError')));
            },
          }),
        ),
      );
      const events: AssistantStreamEvent[] = [];

      for await (const event of TestBed.inject(AssistantStream).send(REQUEST, controller.signal)) {
        events.push(event);
        controller.abort();
      }

      expect(events).toEqual([{ event: 'text', data: { delta: 'a' } }]);
    });

    it('s’arrête sans erreur quand le signal est déclenché avant la réponse', async () => {
      const controller = new AbortController();
      fetchMock.mockImplementation(async () => {
        controller.abort();
        throw new DOMException('Aborted', 'AbortError');
      });

      expect(await collect(controller.signal)).toEqual([]);
    });

    it('n’appelle pas fetch quand le signal est déjà déclenché', async () => {
      const controller = new AbortController();
      controller.abort();

      expect(await collect(controller.signal)).toEqual([]);
      expect(fetchMock).not.toHaveBeenCalled();
    });

    it('annule la lecture quand le consommateur quitte la boucle', async () => {
      const cancelled = vi.fn();
      fetchMock.mockResolvedValue(
        eventStream(
          new ReadableStream<Uint8Array>({
            start(stream) {
              stream.enqueue(encoder.encode(sse('text', { delta: 'a' })));
            },
            cancel: cancelled,
          }),
        ),
      );

      for await (const event of TestBed.inject(AssistantStream).send(REQUEST)) {
        expect(event.event).toBe('text');
        break;
      }

      expect(cancelled).toHaveBeenCalled();
    });
  });
});
