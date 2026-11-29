import type {
  AlternateRecipeDto,
  InfeasibleProblem,
  ItemDto,
  MamTreeDto,
  PlanResponse,
  ResourceDto,
  StepDto,
  UnboundedProblem,
} from '../api/generated';

// Réponses d'exemple pour les tests, typées par le client généré : un changement de contrat casse la compilation.

export const COMPUTER: ItemDto = { id: 'Desc_Computer_C', name: 'Ordinateur', form: 'SOLID' };
export const PLASTIC: ItemDto = { id: 'Desc_Plastic_C', name: 'Plastique', form: 'SOLID' };
export const COPPER_ORE: ItemDto = { id: 'Desc_OreCopper_C', name: 'Minerai de cuivre', form: 'SOLID' };
export const CRUDE_OIL: ItemDto = { id: 'Desc_LiquidOil_C', name: 'Pétrole brut', form: 'LIQUID' };
export const HEAVY_OIL: ItemDto = { id: 'Desc_HeavyOilResidue_C', name: 'Résidus de pétrole lourd', form: 'LIQUID' };
export const ELECTROMAGNETIC_ROD: ItemDto = { id: 'Desc_ElectromagneticControlRod_C', name: 'Barre de contrôle électromagnétique', form: 'SOLID' };
export const CIRCUIT_BOARD: ItemDto = { id: 'Desc_CircuitBoard_C', name: 'Circuit imprimé', form: 'SOLID' };

export const ITEMS: ItemDto[] = [CIRCUIT_BOARD, COPPER_ORE, COMPUTER, CRUDE_OIL, PLASTIC, HEAVY_OIL];

/** Deux items de même nom (D-105), comme le jeu en contient : à ajouter à ITEMS dans les tests qui en ont besoin. */
export const TWIN_A: ItemDto = { id: 'Desc_TwinA_C', name: 'Jumeau', form: 'SOLID' };
export const TWIN_B: ItemDto = { id: 'Desc_TwinB_C', name: 'Jumeau', form: 'LIQUID' };

export const step = (
  recipeId: string,
  recipeName: string,
  machineName: string,
  exact: number,
  rounded: number,
  clockPercent: number,
  power: number,
  inputs: { item: ItemDto; ratePerMinute: number }[],
  outputs: { item: ItemDto; ratePerMinute: number }[],
  alternate = false,
): StepDto => ({
  id: `recipe:${recipeId}`,
  recipe: { id: recipeId, name: recipeName, alternate },
  machine: { id: `Build_${machineName}`, name: machineName },
  machines: { exact, rounded, clockPercent },
  powerMW: { min: power, max: power },
  inputs,
  outputs,
});

export const COMPUTER_PLAN: PlanResponse = {
  mode: 'FIXED',
  scale: 1,
  bottlenecks: [],
  targets: [{ id: 'target:Desc_Computer_C', item: COMPUTER, ratePerMinute: 5 }],
  rawResources: [
    { id: 'source:Desc_OreCopper_C', item: COPPER_ORE, ratePerMinute: 120 },
    { id: 'source:Desc_LiquidOil_C', item: CRUDE_OIL, ratePerMinute: 240 },
  ],
  byProducts: [{ id: 'surplus:Desc_HeavyOilResidue_C', item: HEAVY_OIL, ratePerMinute: 80, sinkPointsPerMinute: 0 }],
  steps: [
    step('Recipe_Computer_C', 'Ordinateur', 'Façonneuse', 2, 2, 100, 110,
      [{ item: CIRCUIT_BOARD, ratePerMinute: 20 }, { item: PLASTIC, ratePerMinute: 80 }],
      [{ item: COMPUTER, ratePerMinute: 5 }]),
    step('Recipe_CircuitBoard_C', 'Circuit imprimé', 'Assembleuse', 2.6667, 3, 88.8889, 40,
      [{ item: PLASTIC, ratePerMinute: 80 }],
      [{ item: CIRCUIT_BOARD, ratePerMinute: 20 }]),
    step('Recipe_Plastic_C', 'Plastique', 'Raffinerie', 8, 8, 100, 240,
      [{ item: CRUDE_OIL, ratePerMinute: 240 }],
      [{ item: PLASTIC, ratePerMinute: 160 }, { item: HEAVY_OIL, ratePerMinute: 80 }]),
  ],
  edges: [
    { from: 'source:Desc_LiquidOil_C', to: 'recipe:Recipe_Plastic_C', item: 'Desc_LiquidOil_C', ratePerMinute: 240 },
    { from: 'recipe:Recipe_Plastic_C', to: 'recipe:Recipe_CircuitBoard_C', item: 'Desc_Plastic_C', ratePerMinute: 80 },
    { from: 'recipe:Recipe_Plastic_C', to: 'recipe:Recipe_Computer_C', item: 'Desc_Plastic_C', ratePerMinute: 80 },
    { from: 'recipe:Recipe_Plastic_C', to: 'surplus:Desc_HeavyOilResidue_C', item: 'Desc_HeavyOilResidue_C', ratePerMinute: 80 },
    { from: 'recipe:Recipe_CircuitBoard_C', to: 'recipe:Recipe_Computer_C', item: 'Desc_CircuitBoard_C', ratePerMinute: 20 },
    { from: 'recipe:Recipe_Computer_C', to: 'target:Desc_Computer_C', item: 'Desc_Computer_C', ratePerMinute: 5 },
  ],
  summary: {
    machines: { exact: 24.6667, rounded: 26 },
    powerMW: { clocked: { min: 438, max: 438 }, atFullClock: { min: 445, max: 445 } },
    sinkPointsPerMinute: 0,
  },
};

export const ALTERNATES: AlternateRecipeDto[] = [
  {
    id: 'Recipe_Alternate_Computer_1_C',
    name: 'Ordinateur en caterium',
    machine: { id: 'Build_Manufacturer', name: 'Façonneuse' },
    outputs: [{ item: COMPUTER, ratePerMinute: 3.75 }],
  },
  {
    id: 'Recipe_Alternate_RecycledPlastic_C',
    name: 'Plastique recyclé',
    machine: { id: 'Build_Refinery', name: 'Raffinerie' },
    outputs: [{ item: PLASTIC, ratePerMinute: 60 }],
  },
  {
    id: 'Recipe_Alternate_ElectroAluminumScrap_C',
    name: 'Barre électromagnétique alternative',
    machine: { id: 'Build_Assembler', name: 'Assembleuse' },
    outputs: [{ item: ELECTROMAGNETIC_ROD, ratePerMinute: 2 }],
  },
];

export const PARTIAL_PROBLEM: InfeasibleProblem = {
  type: '/problems/infeasible-plan',
  title: 'Plan impossible',
  status: 422,
  detail: 'Objectif atteignable à 63 %.',
  instance: '/api/plans',
  reason: 'LP_INFEASIBLE',
  scale: 0.63,
  bottlenecks: [{ kind: 'CAP', item: CRUDE_OIL }],
  unreachableTargets: [],
  missingSources: [],
  partialPlan: COMPUTER_PLAN,
};

export const ZERO_PROBLEM: InfeasibleProblem = {
  ...PARTIAL_PROBLEM,
  detail: 'Aucune fraction de l’objectif n’est atteignable.',
  scale: 0,
  bottlenecks: [{ kind: 'FORBIDDEN_SURPLUS', item: HEAVY_OIL }],
  partialPlan: undefined,
};

export const UNREACHABLE_PROBLEM: InfeasibleProblem = {
  ...ZERO_PROBLEM,
  detail: 'Ordinateur n’est pas productible au palier 9.',
  reason: 'UNREACHABLE',
  bottlenecks: [],
  unreachableTargets: [COMPUTER],
  missingSources: [CRUDE_OIL],
};

/** Sources plafonnables de GET /api/resources, dans l'ordre du catalogue. */
export const RESOURCES: ResourceDto[] = [
  { item: COPPER_ORE, mapMaximumPerMinute: 36900 },
  { item: CRUDE_OIL, mapMaximumPerMinute: 12600 },
];

/** Plan maximisé : proportion 2, λ = 2,6249, limité par le plafond de pétrole et le surplus de résidus. */
export const MAXIMISED_PLAN: PlanResponse = {
  ...COMPUTER_PLAN,
  mode: 'MAXIMISE',
  scale: 2.6249,
  targets: [{ id: 'target:Desc_Computer_C', item: COMPUTER, ratePerMinute: 5.2498 }],
  bottlenecks: [
    { kind: 'CAP', item: CRUDE_OIL },
    { kind: 'FORBIDDEN_SURPLUS', item: HEAVY_OIL },
  ],
};

export const UNBOUNDED: UnboundedProblem = {
  type: '/problems/unbounded-plan',
  title: 'Production illimitée',
  status: 422,
  detail: 'Rien ne limite la production de Eau : passe en mode débit fixe.',
  instance: '/api/plans',
  unboundedTargets: [{ id: 'Desc_Water_C', name: 'Eau', form: 'LIQUID' }],
};

/**
 * Recherches du MAM de GET /api/mam-research (D-95) : « Turbocarburant » accorde aussi l'alternative du plastique
 * recyclé de ALTERNATES, comme en jeu elle accorde celles du turbocarburant conditionné (D-100).
 */
export const MAM_RESEARCH: MamTreeDto[] = [
  {
    id: 'sulfur',
    name: 'Soufre',
    researches: [
      {
        id: 'Research_Sulfur_TurboFuel_C',
        name: 'Turbocarburant',
        recipes: [
          { id: 'Recipe_Alternate_RecycledPlastic_C', name: 'Plastique recyclé', alternate: true },
          { id: 'Recipe_Alternate_Turbofuel_C', name: 'Turbocarburant', alternate: false },
        ],
      },
      {
        id: 'Research_Sulfur_1_C',
        name: 'Poudre noire',
        recipes: [{ id: 'Recipe_Gunpowder_C', name: 'Poudre noire', alternate: false }],
      },
    ],
  },
  {
    id: 'mycelia',
    name: 'Mycélium',
    researches: [{ id: 'Research_Mycelia_2_C', name: 'Tissu', recipes: [{ id: 'Recipe_Fabric_C', name: 'Tissu', alternate: false }] }],
  },
];
