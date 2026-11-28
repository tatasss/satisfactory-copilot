import { Graph, layout } from '@dagrejs/dagre';

import type { ItemDto, PlanResponse } from '../../../api/generated';
import { type ItemForm, formatNumber, formatRate } from '../../../shared/format/format';

/** Sens du graphe (D-42) : de gauche à droite, ou de haut en bas. */
export type Orientation = 'horizontal' | 'vertical';

/** Position (coin haut gauche) et taille d'un nœud, en pixels du graphe. */
interface Box {
  readonly id: string;
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

/** Étape (recette) : « Façonneuse ×2 », recette et badge alt, débit du produit principal (D-44). */
export interface StepNode extends Box {
  readonly kind: 'step';
  readonly title: string;
  readonly recipe: string;
  readonly alternate: boolean;
  readonly rate: string;
  /** L'étape alimente un objectif : elle est surlignée (D-39). */
  readonly objective: boolean;
}

/** Ressource brute extraite de la carte. */
export interface RawNode extends Box {
  readonly kind: 'raw';
  readonly item: string;
  readonly rate: string;
  /** La ressource est elle-même demandée comme objectif : elle est surlignée (D-39). */
  readonly objective: boolean;
}

/** Sous-produit envoyé à l'AWESOME Sink (D-40). */
export interface ByProductNode extends Box {
  readonly kind: 'byProduct';
  readonly item: string;
  readonly rate: string;
  readonly sinkPoints: string;
}

export type GraphNode = StepNode | RawNode | ByProductNode;

/** Lien entre deux nœuds, libellé par son débit (D-41). */
export interface GraphEdge {
  readonly id: string;
  readonly from: string;
  readonly to: string;
  readonly label: string;
  /** Le lien part vers un sous-produit : il est en pointillés (D-40). */
  readonly byProduct: boolean;
}

/** Graphe positionné, prêt à rendre. `width` et `height` : boîte englobante des nœuds, celle qu'ajuste Foblex. */
export interface PlanGraph {
  readonly nodes: readonly GraphNode[];
  readonly edges: readonly GraphEdge[];
  readonly width: number;
  readonly height: number;
}

/** Largeur d'un nœud, reprise par le SCSS de `graph-node` (`--node-width`). */
export const NODE_WIDTH = 200;
/** Hauteur d'un nœud d'étape ou de ressource brute (trois lignes). */
export const NODE_HEIGHT = 72;
/** Hauteur d'un nœud sous-produit (quatre lignes). */
export const BY_PRODUCT_NODE_HEIGHT = 92;

/** Largeur moyenne d'un caractère du libellé de lien (Roboto Mono, label-small) et hauteur du libellé. */
const LABEL_CHAR_WIDTH = 7;
const LABEL_HEIGHT = 20;
const LABEL_PADDING = 12;

/** Sous cette échelle d'ajustement, le plan ne tient plus lisiblement dans la zone : la mini-carte s'affiche (D-43). */
export const MINIMAP_SCALE_THRESHOLD = 0.6;

const TARGET_PREFIX = 'target:';
const SURPLUS_PREFIX = 'surplus:';

const pointsFormat = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });

/**
 * Échelle que donne l'ajustement à l'écran de Foblex (`FitToFlow.fitToParent`) : la boîte des nœuds, plus la marge
 * une fois, doit tenir dans la zone, sans dépasser `maxScale`. Calculée ici plutôt que relue sur Foblex, qui
 * n'applique la nouvelle échelle qu'après coup.
 */
export function fitScale(
  graph: { readonly width: number; readonly height: number },
  zone: { readonly width: number; readonly height: number },
  padding: number,
  maxScale: number,
): number {
  if (graph.width <= 0 || graph.height <= 0) {
    return maxScale;
  }
  return Math.min(maxScale, zone.width / (graph.width + padding), zone.height / (graph.height + padding));
}

/** La mini-carte s'affiche quand l'échelle obtenue par l'ajustement à l'écran est sous le seuil (D-43). */
export function showMinimap(fitScale: number): boolean {
  return fitScale < MINIMAP_SCALE_THRESHOLD;
}

/**
 * Place le plan en couches avec dagre (D-46) : un nœud par étape, ressource brute et sous-produit, aucun pour les
 * objectifs (D-39), un lien par arc du plan sauf ceux qui vont vers un objectif. Fonction pure, sans DOM.
 */
export function layoutPlan(plan: PlanResponse, orientation: Orientation): PlanGraph {
  const items = indexItems(plan);
  const nodes = buildNodes(plan);
  const mainItems = new Map<string, string>([
    ...plan.steps.map((step) => [step.id, step.outputs[0]?.item.id ?? ''] as const),
    ...plan.rawResources.map((raw) => [raw.id, raw.item.id] as const),
  ]);
  const edges = plan.edges
    .filter((edge) => nodes.has(edge.from) && nodes.has(edge.to))
    .map((edge): GraphEdge => {
      const item = items.get(edge.item);
      const rate = formatRate(edge.ratePerMinute, item?.form ?? 'SOLID');
      const byProduct = edge.to.startsWith(SURPLUS_PREFIX);
      const named = !byProduct && mainItems.get(edge.from) !== edge.item;
      return {
        id: `${edge.from}->${edge.to}:${edge.item}`,
        from: edge.from,
        to: edge.to,
        label: named ? `${item?.name ?? edge.item} · ${rate}` : rate,
        byProduct,
      };
    });

  const graph = new Graph({ multigraph: true });
  graph.setGraph({ rankdir: orientation === 'horizontal' ? 'LR' : 'TB', nodesep: 32, ranksep: 80, edgesep: 16 });
  graph.setDefaultEdgeLabel(() => ({}));
  for (const node of nodes.values()) {
    graph.setNode(node.id, { width: node.width, height: node.height });
  }
  for (const edge of edges) {
    graph.setEdge(
      edge.from,
      edge.to,
      { width: edge.label.length * LABEL_CHAR_WIDTH + LABEL_PADDING, height: LABEL_HEIGHT, labelpos: 'c' },
      edge.id,
    );
  }
  layout(graph);

  const centered = [...nodes.values()].map((node): GraphNode => {
    const center = graph.node(node.id);
    return { ...node, x: center.x - node.width / 2, y: center.y - node.height / 2 };
  });
  // Origine au coin de la boîte des nœuds (dagre peut décaler les nœuds pour la place des libellés).
  const left = Math.min(...centered.map((node) => node.x));
  const top = Math.min(...centered.map((node) => node.y));
  const placed = centered.map((node): GraphNode => ({ ...node, x: node.x - left, y: node.y - top }));
  return {
    nodes: placed,
    edges,
    width: placed.length ? Math.max(...placed.map((node) => node.x + node.width)) : 0,
    height: placed.length ? Math.max(...placed.map((node) => node.y + node.height)) : 0,
  };
}

/** Index des items dénormalisés de la réponse : les arcs ne portent que l'identifiant de leur item. */
function indexItems(plan: PlanResponse): Map<string, ItemDto> {
  const items = new Map<string, ItemDto>();
  const add = (item: ItemDto) => items.set(item.id, item);
  plan.targets.forEach((target) => add(target.item));
  plan.rawResources.forEach((raw) => add(raw.item));
  plan.byProducts.forEach((byProduct) => add(byProduct.item));
  plan.steps.forEach((step) => [...step.inputs, ...step.outputs].forEach((rate) => add(rate.item)));
  return items;
}

/** Nœuds sans position, dans l'ordre du contrat : étapes, ressources brutes, sous-produits. */
function buildNodes(plan: PlanResponse): Map<string, GraphNode> {
  const objectives = new Set(
    plan.edges.filter((edge) => edge.to.startsWith(TARGET_PREFIX)).map((edge) => edge.from),
  );
  const rate = (ratePerMinute: number, form: ItemForm) => formatRate(ratePerMinute, form);
  const nodes: GraphNode[] = [
    ...plan.steps.map((step): StepNode => {
      const main = step.outputs[0];
      return {
        kind: 'step',
        id: step.id,
        title: `${step.machine.name} ×${formatNumber(step.machines.exact)}`,
        recipe: step.recipe.name,
        alternate: step.recipe.alternate,
        rate: main ? rate(main.ratePerMinute, main.item.form) : '',
        objective: objectives.has(step.id),
        x: 0,
        y: 0,
        width: NODE_WIDTH,
        height: NODE_HEIGHT,
      };
    }),
    ...plan.rawResources.map((raw): RawNode => ({
      kind: 'raw',
      id: raw.id,
      item: raw.item.name,
      rate: rate(raw.ratePerMinute, raw.item.form),
      objective: objectives.has(raw.id),
      x: 0,
      y: 0,
      width: NODE_WIDTH,
      height: NODE_HEIGHT,
    })),
    ...plan.byProducts.map((byProduct): ByProductNode => ({
      kind: 'byProduct',
      id: byProduct.id,
      item: byProduct.item.name,
      rate: rate(byProduct.ratePerMinute, byProduct.item.form),
      sinkPoints: `${pointsFormat.format(byProduct.sinkPointsPerMinute)} points/min`,
      x: 0,
      y: 0,
      width: NODE_WIDTH,
      height: BY_PRODUCT_NODE_HEIGHT,
    })),
  ];
  return new Map(nodes.map((node) => [node.id, node]));
}
