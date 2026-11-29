import { describe, expect, it } from 'vitest';

import type { PlanResponse } from '../../../api/generated';
import { COMPUTER_PLAN, COPPER_ORE, CRUDE_OIL, HEAVY_OIL, PLASTIC, step } from '../../../testing/samples';
import { MINIMAP_SCALE_THRESHOLD, type GraphNode, fitScale, layoutPlan, showMinimap } from './plan-layout';

const nodeById = (nodes: readonly GraphNode[], id: string): GraphNode => {
  const node = nodes.find((candidate) => candidate.id === id);
  if (!node) {
    throw new Error(`nœud absent : ${id}`);
  }
  return node;
};

type Rect = Pick<GraphNode, 'x' | 'y' | 'width' | 'height'>;

const overlaps = (a: Rect, b: Rect): boolean =>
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

  it('mesure le graphe par la boîte englobante de ses nœuds, de ses libellés et de ses points de passage', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');
    const boxes: Rect[] = [
      ...graph.nodes,
      ...graph.edges.map((edge) => edge.labelBox),
      ...graph.edges.flatMap((edge) => edge.waypoints.map((point) => ({ ...point, width: 0, height: 0 }))),
    ];

    expect(Math.min(...boxes.map((box) => box.x))).toBe(0);
    expect(Math.min(...boxes.map((box) => box.y))).toBe(0);
    expect(graph.width).toBe(Math.max(...boxes.map((box) => box.x + box.width)));
    expect(graph.height).toBe(Math.max(...boxes.map((box) => box.y + box.height)));
  });

  it('passe à chaque lien les points de passage de dagre, entre ses deux nœuds et dans le graphe (D-87)', () => {
    for (const orientation of ['horizontal', 'vertical'] as const) {
      const graph = layoutPlan(COMPUTER_PLAN, orientation);

      for (const edge of graph.edges) {
        expect(edge.waypoints.length, edge.id).toBeGreaterThan(0);
        for (const point of edge.waypoints) {
          expect(point.x, edge.id).toBeGreaterThanOrEqual(0);
          expect(point.y, edge.id).toBeGreaterThanOrEqual(0);
          expect(point.x, edge.id).toBeLessThanOrEqual(graph.width);
          expect(point.y, edge.id).toBeLessThanOrEqual(graph.height);
        }
      }
    }
  });

  it('fait passer les liens en avant entre la sortie du nœud de départ et l’entrée du nœud d’arrivée', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');
    const fromOil = graph.edges.find((edge) => edge.from === 'source:Desc_LiquidOil_C');
    const oil = nodeById(graph.nodes, 'source:Desc_LiquidOil_C');
    const plastic = nodeById(graph.nodes, 'recipe:Recipe_Plastic_C');

    for (const point of fromOil?.waypoints ?? []) {
      expect(point.x).toBeGreaterThanOrEqual(oil.x + oil.width);
      expect(point.x).toBeLessThanOrEqual(plastic.x);
    }
  });

  it('pose le libellé de chaque lien sur un de ses points de passage : le lien passe sous son libellé (D-87)', () => {
    for (const orientation of ['horizontal', 'vertical'] as const) {
      for (const edge of layoutPlan(COMPUTER_PLAN, orientation).edges) {
        const center = { x: edge.labelBox.x + edge.labelBox.width / 2, y: edge.labelBox.y + edge.labelBox.height / 2 };
        const nearest = Math.min(...edge.waypoints.map((point) => Math.hypot(point.x - center.x, point.y - center.y)));
        expect(nearest, edge.id).toBeLessThan(0.5);
      }
    }
  });

  it('ne superpose aucun libellé à un autre libellé ni à un nœud, et le graphe les contient tous (D-87)', () => {
    for (const orientation of ['horizontal', 'vertical'] as const) {
      const graph = layoutPlan(COMPUTER_PLAN, orientation);
      const boxes = [...graph.nodes, ...graph.edges.map((edge) => ({ ...edge.labelBox, id: `libellé ${edge.id}` }))];

      for (const [index, box] of boxes.entries()) {
        for (const other of boxes.slice(index + 1)) {
          expect(overlaps(box, other), `${box.id} / ${other.id}`).toBe(false);
        }
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.y).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(graph.width);
        expect(box.y + box.height).toBeLessThanOrEqual(graph.height);
      }
    }
  });

  it('réserve au libellé une place qui grandit avec son texte', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');
    const [short, long] = [...graph.edges].sort((a, b) => a.label.length - b.label.length).filter((_, i, all) => i === 0 || i === all.length - 1);

    expect(long.labelBox.width).toBeGreaterThan(short.labelBox.width);
    expect(short.labelBox.height).toBe(long.labelBox.height);
  });

  it('réserve au libellé la largeur mesurée, arrondie au pixel supérieur, plus la marge (D-90)', () => {
    const measure = (label: string) => label.length * 5.2;
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal', measure);

    for (const edge of graph.edges) {
      expect(edge.labelBox.width).toBe(Math.ceil(measure(edge.label)) + 12);
    }
  });

  it('estime la largeur à 7 px par caractère sans mesure fournie (D-90)', () => {
    const graph = layoutPlan(COMPUTER_PLAN, 'horizontal');

    for (const edge of graph.edges) {
      expect(edge.labelBox.width).toBe(edge.label.length * 7 + 12);
    }
  });

  it('fait contourner le lien de retour d’une boucle par des points de passage hors de la ligne droite', () => {
    const plan: PlanResponse = {
      ...COMPUTER_PLAN,
      edges: [
        ...COMPUTER_PLAN.edges,
        { from: 'recipe:Recipe_Computer_C', to: 'recipe:Recipe_Plastic_C', item: PLASTIC.id, ratePerMinute: 1 },
      ],
    };
    const graph = layoutPlan(plan, 'horizontal');
    const back = graph.edges.find((edge) => edge.from === 'recipe:Recipe_Computer_C' && edge.to === 'recipe:Recipe_Plastic_C');
    const computer = nodeById(graph.nodes, 'recipe:Recipe_Computer_C');
    const plastic = nodeById(graph.nodes, 'recipe:Recipe_Plastic_C');

    expect(back?.waypoints.length).toBeGreaterThan(0);
    // Le lien repart vers la gauche : ses points de passage restent entre les côtés extérieurs des deux nœuds (les
    // coudes voisins d'un connecteur peuvent être dans l'emprise de son nœud, qui les cache).
    const xs = back?.waypoints.map((point) => point.x) ?? [];
    expect(Math.max(...xs)).toBeLessThanOrEqual(computer.x + computer.width);
    expect(Math.min(...xs)).toBeGreaterThanOrEqual(plastic.x);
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

/** Une ressource qui alimente cinq étapes : dagre empile leurs libellés dans une même colonne. */
const FAN_OUT_PLAN: PlanResponse = {
  ...COMPUTER_PLAN,
  targets: [],
  byProducts: [],
  rawResources: [{ id: `source:${COPPER_ORE.id}`, item: COPPER_ORE, ratePerMinute: 50 }],
  steps: ['A', 'B', 'C', 'D', 'E'].map((suffix) =>
    step(`Recipe_${suffix}_C`, `Recette ${suffix}`, 'Fonderie', 1, 1, 100, 4, [{ item: COPPER_ORE, ratePerMinute: 10 }], [{ item: PLASTIC, ratePerMinute: 10 }]),
  ),
  edges: ['A', 'B', 'C', 'D', 'E'].map((suffix) => ({
    from: `source:${COPPER_ORE.id}`,
    to: `recipe:Recipe_${suffix}_C`,
    item: COPPER_ORE.id,
    ratePerMinute: 10,
  })),
};

const LOOP_PLAN: PlanResponse = {
  ...COMPUTER_PLAN,
  edges: [...COMPUTER_PLAN.edges, { from: 'recipe:Recipe_Computer_C', to: 'recipe:Recipe_Plastic_C', item: PLASTIC.id, ratePerMinute: 1 }],
};

/**
 * Un lien long (source → B) traverse le rang des libellés de A → B, larges parce qu'ils nomment leur item : son nœud
 * factice y est au centre d'une colonne plus large que l'espace entre les rangs.
 */
const LONG_EDGE_PLAN: PlanResponse = {
  ...COMPUTER_PLAN,
  targets: [],
  byProducts: [],
  rawResources: [{ id: `source:${CRUDE_OIL.id}`, item: CRUDE_OIL, ratePerMinute: 90 }],
  steps: [
    step('Recipe_A_C', 'Recette A', 'Raffinerie', 1, 1, 100, 30, [{ item: CRUDE_OIL, ratePerMinute: 30 }], [{ item: PLASTIC, ratePerMinute: 20 }, { item: HEAVY_OIL, ratePerMinute: 10 }]),
    step('Recipe_A2_C', 'Recette A2', 'Raffinerie', 1, 1, 100, 30, [{ item: CRUDE_OIL, ratePerMinute: 30 }], [{ item: PLASTIC, ratePerMinute: 20 }, { item: HEAVY_OIL, ratePerMinute: 10 }]),
    step('Recipe_B_C', 'Recette B', 'Raffinerie', 1, 1, 100, 30, [{ item: CRUDE_OIL, ratePerMinute: 30 }, { item: HEAVY_OIL, ratePerMinute: 20 }], [{ item: PLASTIC, ratePerMinute: 10 }]),
  ],
  edges: [
    { from: `source:${CRUDE_OIL.id}`, to: 'recipe:Recipe_A_C', item: CRUDE_OIL.id, ratePerMinute: 30 },
    { from: `source:${CRUDE_OIL.id}`, to: 'recipe:Recipe_A2_C', item: CRUDE_OIL.id, ratePerMinute: 30 },
    { from: 'recipe:Recipe_A_C', to: 'recipe:Recipe_B_C', item: HEAVY_OIL.id, ratePerMinute: 10 },
    { from: 'recipe:Recipe_A2_C', to: 'recipe:Recipe_B_C', item: HEAVY_OIL.id, ratePerMinute: 10 },
    { from: `source:${CRUDE_OIL.id}`, to: 'recipe:Recipe_B_C', item: CRUDE_OIL.id, ratePerMinute: 30 },
  ],
};

describe('tracé des liens (D-87)', () => {
  /** Connecteurs tels que les place `graph-node.scss` : milieu des côtés gauche / droit, ou haut / bas. */
  const connector = (node: GraphNode, side: 'in' | 'out', orientation: 'horizontal' | 'vertical') =>
    orientation === 'horizontal'
      ? { x: side === 'out' ? node.x + node.width : node.x, y: node.y + node.height / 2 }
      : { x: node.x + node.width / 2, y: side === 'out' ? node.y + node.height : node.y };

  /** Le tracé complet d'un lien : connecteur de sortie, points de passage, connecteur d'entrée. */
  const route = (graph: ReturnType<typeof layoutPlan>, edge: (typeof graph.edges)[number], orientation: 'horizontal' | 'vertical') => [
    connector(nodeById(graph.nodes, edge.from), 'out', orientation),
    ...edge.waypoints,
    connector(nodeById(graph.nodes, edge.to), 'in', orientation),
  ];

  /** Un segment horizontal ou vertical traverse-t-il l'intérieur du rectangle (bords exclus) ? */
  const crosses = (a: { x: number; y: number }, b: { x: number; y: number }, box: Rect): boolean => {
    const [x1, x2] = [Math.min(a.x, b.x), Math.max(a.x, b.x)];
    const [y1, y2] = [Math.min(a.y, b.y), Math.max(a.y, b.y)];
    return x1 < box.x + box.width - 1 && x2 > box.x + 1 && y1 < box.y + box.height - 1 && y2 > box.y + 1;
  };

  const cases = [
    ['le plan de l’ordinateur', COMPUTER_PLAN],
    ['une ressource à cinq sorties', FAN_OUT_PLAN],
    ['un plan avec une boucle', LOOP_PLAN],
    ['un lien long à travers une colonne de libellés larges', LONG_EDGE_PLAN],
  ] as const;

  for (const [name, plan] of cases) {
    for (const orientation of ['horizontal', 'vertical'] as const) {
      it(`trace chaque lien à angles droits, sans passer sous un autre libellé ni un autre nœud : ${name}, ${orientation}`, () => {
        const graph = layoutPlan(plan, orientation);

        for (const edge of graph.edges) {
          const points = route(graph, edge, orientation);
          const foreign: (Rect & { id: string })[] = [
            ...graph.nodes.filter((node) => node.id !== edge.from && node.id !== edge.to),
            ...graph.edges.filter((other) => other.id !== edge.id).map((other) => ({ ...other.labelBox, id: `libellé ${other.id}` })),
          ];
          for (let index = 1; index < points.length; index++) {
            const [a, b] = [points[index - 1], points[index]];
            expect(Math.abs(a.x - b.x) < 0.01 || Math.abs(a.y - b.y) < 0.01, `${edge.id}, segment ${index}`).toBe(true);
            for (const box of foreign) {
              expect(crosses(a, b, box), `${edge.id}, segment ${index} / ${box.id}`).toBe(false);
            }
          }
        }
      });
    }
  }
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
