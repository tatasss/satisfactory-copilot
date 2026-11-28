import { describe, expect, it } from 'vitest';

import type { PlanResponse } from '../../../api/generated';
import { COMPUTER_PLAN, COPPER_ORE, HEAVY_OIL, PLASTIC, step } from '../../../testing/samples';
import { MINIMAP_SCALE_THRESHOLD, type GraphNode, fitScale, layoutPlan, showMinimap } from './plan-layout';

const nodeById = (nodes: readonly GraphNode[], id: string): GraphNode => {
  const node = nodes.find((candidate) => candidate.id === id);
  if (!node) {
    throw new Error(`nœud absent : ${id}`);
  }
  return node;
};

const overlaps = (a: GraphNode, b: GraphNode): boolean =>
  a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height;

describe('layoutPlan', () => {
  it('crée un nœud par étape, ressource brute et sous-produit, sans nœud pour les objectifs', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    expect(graph.nodes.map((node) => node.id).sort()).toEqual(
      [
        'recipe:Recipe_CircuitBoard_C',
        'recipe:Recipe_Computer_C',
        'recipe:Recipe_Plastic_C',
        'source:Desc_LiquidOil_C',
        'source:Desc_OreCopper_C',
        'surplus:Desc_HeavyOilResidue_C',
      ].sort(),
    );
  });

  it('retire les liens vers un objectif et garde les autres', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    expect(graph.edges).toHaveLength(5);
    expect(graph.edges.some((edge) => edge.to.startsWith('target:'))).toBe(false);
  });

  it("surligne l'étape qui alimente l'objectif, et elle seule", () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    const objectives = graph.nodes.filter((node) => node.kind === 'step' && node.objective).map((node) => node.id);
    expect(objectives).toEqual(['recipe:Recipe_Computer_C']);
  });

  it("décrit une étape par sa machine et son nombre exact, sa recette et le débit de son produit principal", () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    expect(nodeById(graph.nodes, 'recipe:Recipe_CircuitBoard_C')).toMatchObject({
      kind: 'step',
      title: 'Assembleuse ×2,67',
      recipe: 'Circuit imprimé',
      alternate: false,
      rate: '20 /min',
    });
  });

  it('signale une recette alternative', () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      steps: [step('Recipe_Alternate_RecycledPlastic_C', 'Plastique recyclé', 'Raffinerie', 2, 2, 100, 60, [], [{ item: PLASTIC, ratePerMinute: 60 }], true)],
      edges: [],
    };

    expect(nodeById(layoutPlan(plan, 'horizontal').nodes, 'recipe:Recipe_Alternate_RecycledPlastic_C')).toMatchObject({
      recipe: 'Plastique recyclé',
      alternate: true,
    });
  });

  it("décrit une ressource brute et un sous-produit avec l'unité de leur forme et les points du Sink", () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      byProducts: [{ id: 'surplus:Desc_HeavyOilResidue_C', item: HEAVY_OIL, ratePerMinute: 80, sinkPointsPerMinute: 4800 }],
    };
    const graph = layoutPlan(plan, 'horizontal');

    expect(nodeById(graph.nodes, 'source:Desc_LiquidOil_C')).toMatchObject({ kind: 'raw', item: 'Pétrole brut', rate: '240 m³/min' });
    expect(nodeById(graph.nodes, 'surplus:Desc_HeavyOilResidue_C')).toMatchObject({
      kind: 'byProduct',
      item: 'Résidus de pétrole lourd',
      rate: '80 m³/min',
    });
    // Séparateur de milliers fr-FR : espace fine insécable.
    expect(nodeById(graph.nodes, 'surplus:Desc_HeavyOilResidue_C')).toHaveProperty('sinkPoints', '4 800 points/min');
  });

  it('libelle un lien par son seul débit quand il porte le produit principal du nœud de départ', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    const fromPlastic = graph.edges.find((edge) => edge.to === 'recipe:Recipe_CircuitBoard_C');
    const fromOil = graph.edges.find((edge) => edge.from === 'source:Desc_LiquidOil_C');
    expect(fromPlastic?.label).toBe('80 /min');
    expect(fromOil?.label).toBe('240 m³/min');
  });

  it("nomme l'item d'un lien qui ne porte pas le produit principal du nœud de départ", () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [
        ...COMPUTER_PLAN.edges,
        { from: 'recipe:Recipe_Plastic_C', to: 'recipe:Recipe_CircuitBoard_C', item: HEAVY_OIL.id, ratePerMinute: 10 },
      ],
    };

    const residue = layoutPlan(plan, 'horizontal').edges.find(
      (edge) => edge.to === 'recipe:Recipe_CircuitBoard_C' && edge.label.startsWith('Résidus'),
    );
    expect(residue?.label).toBe('Résidus de pétrole lourd · 10 m³/min');
  });

  it("marque un lien vers un sous-produit et ne le libelle que par son débit", () => {
    const toSurplus = layoutPlan(COMPUTER_PLAN, 'horizontal').edges.find((edge) => edge.to.startsWith('surplus:'));

    expect(toSurplus).toMatchObject({ byProduct: true, label: '80 m³/min' });
    expect(layoutPlan(COMPUTER_PLAN, 'horizontal').edges.filter((edge) => edge.byProduct)).toHaveLength(1);
  });

  it('garde deux liens entre les mêmes nœuds, un par item, avec des identifiants distincts', () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [
        ...COMPUTER_PLAN.edges,
        { from: 'recipe:Recipe_Plastic_C', to: 'recipe:Recipe_CircuitBoard_C', item: HEAVY_OIL.id, ratePerMinute: 10 },
      ],
    };

    const edges = layoutPlan(plan, 'horizontal').edges.filter((edge) => edge.to === 'recipe:Recipe_CircuitBoard_C');
    expect(edges).toHaveLength(2);
    expect(new Set(edges.map((edge) => edge.id)).size).toBe(2);
  });

  it('ignore un lien dont une extrémité ne correspond à aucun nœud', () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [...COMPUTER_PLAN.edges, { from: 'recipe:Inconnue', to: 'recipe:Recipe_Computer_C', item: PLASTIC.id, ratePerMinute: 1 }],
    };

    expect(layoutPlan(plan, 'horizontal').edges).toHaveLength(5);
  });

  it('place un plan qui contient une boucle', () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [
        ...COMPUTER_PLAN.edges,
        { from: 'recipe:Recipe_Computer_C', to: 'recipe:Recipe_Plastic_C', item: PLASTIC.id, ratePerMinute: 1 },
      ],
    };

    const graph = layoutPlan(plan, 'horizontal');
    expect(graph.nodes.every((node) => Number.isFinite(node.x) && Number.isFinite(node.y))).toBe(true);
  });

  it("place les ressources brutes à gauche de l'objectif en horizontal, au-dessus en vertical", () => {
    const horizontal = layoutPlan(COMPUTER_PLAN, 'horizontal').nodes;
    const vertical = layoutPlan(COMPUTER_PLAN, 'vertical').nodes;

    expect(nodeById(horizontal, 'source:Desc_LiquidOil_C').x).toBeLessThan(nodeById(horizontal, 'recipe:Recipe_Computer_C').x);
    expect(nodeById(vertical, 'source:Desc_LiquidOil_C').y).toBeLessThan(nodeById(vertical, 'recipe:Recipe_Computer_C').y);
  });

  it('ne superpose aucun nœud, et le graphe les contient tous', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    for (const [index, node] of graph.nodes.entries()) {
      for (const other of graph.nodes.slice(index + 1)) {
        expect(overlaps(node, other), `${node.id} / ${other.id}`).toBe(false);
      }
      expect(node.x).toBeGreaterThanOrEqual(0);
      expect(node.x + node.width).toBeLessThanOrEqual(graph.width);
      expect(node.y + node.height).toBeLessThanOrEqual(graph.height);
    }
  });

  it('donne un nœud sous-produit plus haut que les autres', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    expect(nodeById(graph.nodes, 'surplus:Desc_HeavyOilResidue_C').height).toBeGreaterThan(
      nodeById(graph.nodes, 'recipe:Recipe_Computer_C').height,
    );
  });

  it('rend le même graphe pour la même entrée', () => {
    expect(layoutPlan(COMPUTER_PLAN, 'vertical')).toEqual(layoutPlan(COMPUTER_PLAN, 'vertical'));
  });

  it('place une ressource brute que rien ne consomme', () => {
    expect(nodeById(layoutPlan(COMPUTER_PLAN, 'horizontal').nodes, `source:${COPPER_ORE.id}`).width).toBeGreaterThan(0);
  });

  it("nomme l'item d'un lien par son identifiant s'il n'apparaît nulle part ailleurs dans la réponse", () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [{ from: 'source:Desc_LiquidOil_C', to: 'recipe:Recipe_Plastic_C', item: 'Desc_Mystere_C', ratePerMinute: 3 }],
    };

    expect(layoutPlan(plan, 'horizontal').edges[0].label).toBe('Desc_Mystere_C · 3 /min');
  });

  it('donne une taille nulle, et finie, à un plan sans nœud', () => {
    const graph = layoutPlan({ ...COMPUTER_PLAN, steps: [], rawResources: [], byProducts: [], edges: [] }, 'horizontal');

    expect(graph).toMatchObject({ width: 0, height: 0 });
  });

  it('mesure le graphe par la boîte englobante de ses nœuds', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    expect(graph.width).toBe(Math.max(...graph.nodes.map((node) => node.x + node.width)) - Math.min(...graph.nodes.map((node) => node.x)));
    expect(Math.min(...graph.nodes.map((node) => node.x))).toBe(0);
    expect(Math.min(...graph.nodes.map((node) => node.y))).toBe(0);
  });

  it("surligne une ressource brute demandée comme objectif", () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      targets: [{ id: `target:${COPPER_ORE.id}`, item: COPPER_ORE, ratePerMinute: 60 }],
      rawResources: [{ id: `source:${COPPER_ORE.id}`, item: COPPER_ORE, ratePerMinute: 60 }],
      steps: [],
      byProducts: [],
      edges: [{ from: `source:${COPPER_ORE.id}`, to: `target:${COPPER_ORE.id}`, item: COPPER_ORE.id, ratePerMinute: 60 }],
    };

    expect(layoutPlan(plan, 'horizontal').nodes).toEqual([expect.objectContaining({ kind: 'raw', objective: true })]);
  });

  it('ne plante pas sur un plan sans lien', () => {
    expect(layoutPlan({ ...COMPUTER_PLAN, edges: [] }, 'horizontal').nodes).toHaveLength(6);
  });
});

describe('showMinimap', () => {
  it("affiche la mini-carte seulement quand l'ajustement descend sous le seuil", () => {
    expect(MINIMAP_SCALE_THRESHOLD).toBe(0.6);
    expect(showMinimap(0.59)).toBe(true);
    expect(showMinimap(0.6)).toBe(false);
    expect(showMinimap(1)).toBe(false);
  });
});

describe('fitScale', () => {
  // Même formule que Foblex (FitToFlow.fitToParent) : la marge s'ajoute une fois à la taille du graphe.
  it('réduit un graphe plus large que la zone, marge comprise', () => {
    expect(fitScale({ width: 1960, height: 400 }, { width: 1000, height: 480 }, 40, 1)).toBe(0.5);
  });

  it('se règle sur la dimension la plus contraignante', () => {
    expect(fitScale({ width: 500, height: 1880 }, { width: 1080, height: 480 }, 40, 1)).toBe(0.25);
  });

  it('ne montre pas la mini-carte pour un graphe qui tient juste au-dessus du seuil', () => {
    expect(showMinimap(fitScale({ width: 1600, height: 300 }, { width: 1000, height: 480 }, 40, 1))).toBe(false);
  });

  it("n'agrandit pas un petit graphe au-delà de l'échelle maximale", () => {
    expect(fitScale({ width: 300, height: 100 }, { width: 1080, height: 480 }, 40, 1)).toBe(1);
  });

  it("vaut l'échelle maximale pour un graphe vide", () => {
    expect(fitScale({ width: 0, height: 0 }, { width: 1080, height: 480 }, 40, 1)).toBe(1);
  });
});
