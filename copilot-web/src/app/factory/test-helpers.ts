import { type WritableSignal, signal } from '@angular/core';
import { vi } from 'vitest';

import type { FactoryReportDto, FactorySnapshotDto } from '../api/generated';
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
