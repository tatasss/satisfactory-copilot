import { type WritableSignal, signal } from '@angular/core';
import { vi } from 'vitest';

import type { AssistantStatusDto, FactoryReportDto, FactorySnapshotDto } from '../api/generated';
import type { AssistantExchange, AssistantState } from './assistant/assistant-state';
import type { SavePhase, SaveProblem, SaveState } from '../shared/savegame/save-state';

// Doublures et utilitaires des tests de factory/ : jamais importés par le code de l'application.

// Les espaces insécables de fr-FR sont normalisés pour la lisibilité des attentes.
const NO_BREAK_SPACES = new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g');

/** Texte visible, nœud par nœud : Angular retire les espaces entre éléments, `textContent` les collerait. */
export function visibleText(element: Element | null): string {
  if (!element) {
    return '';
  }
  const parts: string[] = [];
  const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    parts.push(node.textContent ?? '');
  }
  return parts.join(' ').replace(NO_BREAK_SPACES, ' ').replace(/\s+/g, ' ').replace(/ ([.,)])/g, '$1').trim();
}

/** Double de `SaveState` : ses signals s'écrivent directement, `read` et `clear` s'espionnent. */
export interface FakeSaveState {
  readonly fileName: WritableSignal<string | undefined>;
  readonly phase: WritableSignal<SavePhase>;
  readonly snapshot: WritableSignal<FactorySnapshotDto | undefined>;
  readonly report: WritableSignal<FactoryReportDto | undefined>;
  readonly problem: WritableSignal<SaveProblem | undefined>;
  readonly read: ReturnType<typeof vi.fn<(file: File) => void>>;
  readonly clear: ReturnType<typeof vi.fn<() => void>>;
}

export function fakeSaveState(): FakeSaveState & SaveState {
  const fake: FakeSaveState = {
    fileName: signal<string | undefined>(undefined),
    phase: signal<SavePhase>('idle'),
    snapshot: signal<FactorySnapshotDto | undefined>(undefined),
    report: signal<FactoryReportDto | undefined>(undefined),
    problem: signal<SaveProblem | undefined>(undefined),
    read: vi.fn<(file: File) => void>(),
    clear: vi.fn<() => void>(),
  };
  return fake as FakeSaveState & SaveState;
}

/** Statut d'un serveur dont la clé API est configurée, avec deux modèles et cinq efforts. */
export const ASSISTANT_STATUS: AssistantStatusDto = {
  available: true,
  defaultEffort: 'medium',
  defaultModel: 'sonnet',
  efforts: ['low', 'medium', 'high', 'xhigh', 'max'],
  maxExchanges: 10,
  maxQuestionLength: 2000,
  models: [
    { id: 'sonnet', name: 'Sonnet 5.5' },
    { id: 'haiku', name: 'Haiku 5.5' },
  ],
};

/** Double de `AssistantState` : ses signals s'écrivent directement, ses méthodes s'espionnent (`ask` accepte par défaut). */
export interface FakeAssistantState {
  readonly status: WritableSignal<AssistantStatusDto | undefined>;
  readonly available: WritableSignal<boolean | undefined>;
  readonly statusFailed: WritableSignal<boolean>;
  readonly maxQuestionLength: WritableSignal<number | undefined>;
  readonly model: WritableSignal<string | undefined>;
  readonly effort: WritableSignal<string | undefined>;
  readonly exchanges: WritableSignal<readonly AssistantExchange[]>;
  readonly notice: WritableSignal<string | undefined>;
  readonly streaming: WritableSignal<boolean>;
  readonly limitReached: WritableSignal<boolean>;
  readonly canAsk: WritableSignal<boolean>;
  readonly canRetry: WritableSignal<boolean>;
  readonly summary: WritableSignal<string>;
  readonly modelName: ReturnType<typeof vi.fn<(id: string) => string>>;
  readonly reloadStatus: ReturnType<typeof vi.fn<() => void>>;
  readonly setModel: ReturnType<typeof vi.fn<(id: string) => void>>;
  readonly setEffort: ReturnType<typeof vi.fn<(effort: string) => void>>;
  readonly ask: ReturnType<typeof vi.fn<(question: string) => boolean>>;
  readonly stop: ReturnType<typeof vi.fn<() => void>>;
  readonly retry: ReturnType<typeof vi.fn<() => void>>;
  readonly reset: ReturnType<typeof vi.fn<() => void>>;
}

export function fakeAssistantState(): FakeAssistantState & AssistantState {
  const fake: FakeAssistantState = {
    status: signal<AssistantStatusDto | undefined>(ASSISTANT_STATUS),
    available: signal<boolean | undefined>(true),
    statusFailed: signal(false),
    maxQuestionLength: signal<number | undefined>(ASSISTANT_STATUS.maxQuestionLength),
    model: signal<string | undefined>(ASSISTANT_STATUS.defaultModel),
    effort: signal<string | undefined>(ASSISTANT_STATUS.defaultEffort),
    exchanges: signal<readonly AssistantExchange[]>([]),
    notice: signal<string | undefined>(undefined),
    streaming: signal(false),
    limitReached: signal(false),
    canAsk: signal(true),
    canRetry: signal(false),
    summary: signal('Posez une question sur votre usine'),
    modelName: vi.fn<(id: string) => string>(id => ASSISTANT_STATUS.models.find(model => model.id === id)?.name ?? id),
    reloadStatus: vi.fn<() => void>(),
    setModel: vi.fn<(id: string) => void>(),
    setEffort: vi.fn<(effort: string) => void>(),
    ask: vi.fn<(question: string) => boolean>(() => true),
    stop: vi.fn<() => void>(),
    retry: vi.fn<() => void>(),
    reset: vi.fn<() => void>(),
  };
  return fake as FakeAssistantState & AssistantState;
}
