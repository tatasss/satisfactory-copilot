import { InjectionToken, Service, inject } from '@angular/core';

import type {
  AssistantDoneEvent,
  AssistantErrorEvent,
  AssistantRequestDto,
  AssistantTextEvent,
  AssistantToolEvent,
  InvalidRequestProblem,
} from '../../api/generated';

/**
 * `fetch` du flux de l'assistant (D-135) ; les tests le doublent, comme `SAVE_READER_WORKER_FACTORY`. Il est lié à
 * `globalThis` : appelé détaché, `fetch` lèverait « Illegal invocation ».
 */
export const ASSISTANT_FETCH = new InjectionToken<typeof fetch>('ASSISTANT_FETCH', {
  providedIn: 'root',
  factory: () => (input, init) => globalThis.fetch(input, init),
});

/** Un événement du flux, ou sa fin sans `done` ni `error` (`interrupted` : coupure, délai, réponse qui n'est pas un flux). */
export type AssistantStreamEvent =
  | { event: 'text'; data: AssistantTextEvent }
  | { event: 'tool'; data: AssistantToolEvent }
  | { event: 'done'; data: AssistantDoneEvent }
  | { event: 'error'; data: AssistantErrorEvent }
  | { event: 'interrupted' };

/**
 * Échec avant le flux. `http` : le serveur a répondu autre chose que 200 ; `problem` est son `ProblemDetail` quand le
 * corps en est un (`undefined` sinon, par exemple la page d'erreur d'un relais). `network` : pas de réponse.
 */
export class AssistantRequestError extends Error {
  constructor(
    readonly kind: 'http' | 'network',
    readonly status?: number,
    readonly problem?: InvalidRequestProblem,
  ) {
    super(kind === 'http' ? `Assistant : réponse ${status}` : 'Assistant : réseau en échec');
    this.name = 'AssistantRequestError';
  }
}

const EVENT_NAMES: readonly string[] = ['text', 'tool', 'done', 'error'];

interface RawEvent {
  event: string;
  data: string;
}

/** Lecteur SSE incrémental : des lignes `event:` et `data:`, des blocs séparés par une ligne vide, `:` pour un commentaire. */
class SseParser {
  private buffer = '';
  private event = '';
  private data: string[] = [];

  /** Ajoute du texte décodé et rend les événements que cela complète ; un événement non terminé par une ligne vide reste en attente. */
  push(chunk: string): RawEvent[] {
    this.buffer += chunk;
    const events: RawEvent[] = [];
    let start = 0;
    for (let i = start; i < this.buffer.length; i++) {
      const char = this.buffer[i];
      if (char !== '\n' && char !== '\r') {
        continue;
      }
      // Un \r en fin de paquet peut être le début d'un \r\n : on attend la suite pour ne pas lire une ligne vide de trop.
      if (char === '\r' && i === this.buffer.length - 1) {
        break;
      }
      const raw = this.line(this.buffer.slice(start, i));
      if (raw) {
        events.push(raw);
      }
      if (char === '\r' && this.buffer[i + 1] === '\n') {
        i++;
      }
      start = i + 1;
    }
    this.buffer = this.buffer.slice(start);
    return events;
  }

  private line(line: string): RawEvent | undefined {
    if (line === '') {
      const raw = this.data.length > 0 ? { event: this.event || 'message', data: this.data.join('\n') } : undefined;
      this.event = '';
      this.data = [];
      return raw;
    }
    if (line.startsWith(':')) {
      return undefined;
    }
    const colon = line.indexOf(':');
    const field = colon < 0 ? line : line.slice(0, colon);
    let value = colon < 0 ? '' : line.slice(colon + 1);
    if (value.startsWith(' ')) {
      value = value.slice(1);
    }
    if (field === 'event') {
      this.event = value;
    } else if (field === 'data') {
      this.data.push(value);
    }
    return undefined;
  }
}

/** L'événement typé d'un bloc SSE, ou `undefined` s'il est inconnu ou si son JSON est illisible (ignoré). */
function toEvent(raw: RawEvent): AssistantStreamEvent | undefined {
  if (!EVENT_NAMES.includes(raw.event)) {
    return undefined;
  }
  try {
    return { event: raw.event, data: JSON.parse(raw.data) } as AssistantStreamEvent;
  } catch {
    return undefined;
  }
}

/** Le `ProblemDetail` JSON d'une réponse en erreur, `undefined` si le corps n'en est pas un. */
async function readProblem(response: Response): Promise<InvalidRequestProblem | undefined> {
  try {
    const body: unknown = await response.json();
    return typeof body === 'object' && body !== null && typeof (body as { type?: unknown }).type === 'string'
      ? (body as InvalidRequestProblem)
      : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Pose une question à l'assistant et rend sa réponse au fil de l'eau (D-135). `fetch` et un `ReadableStream` au lieu
 * de `HttpClient` : il faut un `POST` avec corps et les octets dès qu'ils arrivent.
 *
 * Un `AsyncIterable` plutôt que des rappels : l'appelant écrit une boucle `for await`, l'ordre des événements est celui
 * de la boucle, et quitter la boucle (`break`, exception) annule la lecture sans code de plus.
 */
@Service()
export class AssistantStream {
  private readonly fetch = inject(ASSISTANT_FETCH);

  /**
   * Envoie la question et rend les événements : `text`, `tool`, puis `done` ou `error` qui termine le flux. Un flux
   * qui se ferme sans l'un des deux rend `interrupted`. Un échec avant le flux lève {@link AssistantRequestError}.
   * Quand `signal` est déclenché, la lecture s'arrête sans rien rendre de plus ni lever d'erreur.
   */
  async *send(request: AssistantRequestDto, signal?: AbortSignal): AsyncGenerator<AssistantStreamEvent, void, void> {
    if (signal?.aborted) {
      return;
    }
    let response: Response;
    try {
      response = await this.fetch('/api/assistant/messages', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
        body: JSON.stringify(request),
        signal,
      });
    } catch {
      if (signal?.aborted) {
        return;
      }
      throw new AssistantRequestError('network');
    }
    if (!response.ok) {
      throw new AssistantRequestError('http', response.status, await readProblem(response));
    }
    if (!response.body) {
      yield { event: 'interrupted' };
      return;
    }

    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    const parser = new SseParser();
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) {
          break;
        }
        for (const raw of parser.push(decoder.decode(value, { stream: true }))) {
          const event = toEvent(raw);
          if (event) {
            yield event;
            if (event.event === 'done' || event.event === 'error') {
              return;
            }
          }
        }
      }
    } catch {
      // Lecture coupée en cours de flux : traitée comme une fin sans `done`, sauf si c'est l'arrêt demandé.
    } finally {
      // Libère la connexion quand on sort avant la fin (done, error, break de l'appelant) ; sans attendre.
      reader.cancel().catch(() => undefined);
    }
    if (!signal?.aborted) {
      yield { event: 'interrupted' };
    }
  }
}
