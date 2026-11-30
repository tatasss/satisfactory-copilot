import { vi } from 'vitest';
import { signal } from '@angular/core';

import type { FactoryProgressDto, FactoryReportDto, FactorySnapshotDto } from '../api/generated';
import type { SavePhase, SaveProblem } from '../shared/savegame/save-state';

/**
 * Double de `SaveState` pour les tests du panneau Objectif : des signals que le test pose. Comme le vrai, `read` repart
 * à zéro tout de suite (nom du fichier, lecture en cours, plus d'erreur ni de relevé) ; le test fait arriver la suite.
 */
export function fakeSaveState() {
  const fileName = signal<string | undefined>(undefined);
  const phase = signal<SavePhase>('idle');
  const report = signal<FactoryReportDto | undefined>(undefined);
  const problem = signal<SaveProblem | undefined>(undefined);
  return {
    fileName,
    phase,
    snapshot: signal<FactorySnapshotDto | undefined>(undefined),
    report,
    problem,
    read: vi.fn<(file: File) => void>(file => {
      fileName.set(file.name);
      phase.set('reading');
      report.set(undefined);
      problem.set(undefined);
    }),
    clear: vi.fn<() => void>(),
  };
}

export type FakeSaveState = ReturnType<typeof fakeSaveState>;

/** Progression d'une sauvegarde au palier 5, deux jalons sur quatre, avec une alternative de disque dur. */
export const PROGRESS: FactoryProgressDto = {
  schematicIds: ['Schematic_1-1_C', 'Research_Sulfur_1_C', 'Schematic_Alternate_Computer_1_C'],
  highestTier: 5,
  milestonesBought: 2,
  milestonesTotal: 4,
  mamResearchCount: 58,
  alternateRecipeIds: ['Recipe_Alternate_Computer_1_C'],
};

/** Relevé d'usine réduit à sa progression : seule la partie que lit le panneau Objectif. */
export const reportWith = (progress: FactoryProgressDto): FactoryReportDto => ({
  progress,
  balance: [],
  extractors: [],
  underused: [],
  ignored: { noRecipe: [], unknownMachines: [], unknownRecipes: [], unknownSchematics: 0 },
  unmeasured: { machines: [], recipes: [] },
  power: {
    balanceMW: 0,
    capacityMW: 0,
    clockedMaxMW: 0,
    clockedMinMW: 0,
    consumedAverageMW: 0,
    consumedMaxMW: 0,
    consumedMinMW: 0,
    consumption: [],
    producedMW: 0,
    production: [],
    unmeasuredCapacityMW: 0,
    unmeasuredClockedMaxMW: 0,
    unmeasuredClockedMinMW: 0,
  },
});
