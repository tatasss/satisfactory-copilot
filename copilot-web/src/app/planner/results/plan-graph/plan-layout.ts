import { type EdgeLabel, Graph, layout } from '@dagrejs/dagre';

import type { ItemDto, PlanResponse } from '../../../api/generated';
import { type ItemForm, formatNumber, formatRate } from '../../../shared/format/format';

/** Sens du graphe (D-42) : de gauche à droite, ou de haut en bas. */
export type Orientation = 'horizontal' | 'vertical';

/** Rectangle (coin haut gauche et taille), en pixels du graphe. */
export interface Rect {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
}

/** Position et taille d'un nœud. */
interface Box extends Rect {
  readonly id: string;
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

/** Largeur en pixels du texte d'un libellé de lien, sans la marge (D-90). */
export type LabelMeasure = (label: string) => number;

/** Estimation de repli : `LABEL_CHAR_WIDTH` par caractère (D-90). */
export const estimateLabelWidth: LabelMeasure = (label) => label.length * LABEL_CHAR_WIDTH;

/** Point du graphe, en pixels du graphe. */
export interface Point {
  readonly x: number;
  readonly y: number;
}

/** Lien entre deux nœuds, libellé par son débit (D-41). */
export interface GraphEdge {
  readonly id: string;
  readonly from: string;
  readonly to: string;
  readonly label: string;
  /** Le lien part vers un sous-produit : il est en pointillés (D-40). */
  readonly byProduct: boolean;
  /**
   * Points de passage calculés par dagre, sans les deux bouts : Foblex y fait passer le lien (D-87). Tableau non
   * `readonly` parce que `f-connection-waypoints` attend un `IPoint[]` ; le graphe étant en lecture seule, Foblex n'y
   * touche pas.
   */
  readonly waypoints: Point[];
  /**
   * Place que dagre a réservée au libellé (coin haut gauche et taille) : le libellé y est rendu comme un nœud, centré
   * sur un point de passage du lien (D-87).
   */
  readonly labelBox: Rect;
}

/** Graphe positionné, prêt à rendre. `width` et `height` : boîte englobante des nœuds, des points de passage et des libellés. */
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

/**
 * Largeur moyenne d'un caractère du libellé de lien (Roboto Mono, label-small) : estimation de repli quand la mesure
 * réelle est indisponible (D-90). Hauteur du libellé et marge ajoutée à la largeur du texte.
 */
export const LABEL_CHAR_WIDTH = 7;
const LABEL_HEIGHT = 20;
const LABEL_PADDING = 12;
/** Sous cet écart (en pixels), deux points sont alignés : pas de coude entre eux. */
const ALIGNED = 0.5;

/** Sous cette échelle d'ajustement, le plan ne tient plus lisiblement dans la zone : la mini-carte s'affiche (D-43). */
export const MINIMAP_SCALE_THRESHOLD = 0.6;

const TARGET_PREFIX = 'target:';
const SURPLUS_PREFIX = 'surplus:';

const pointsFormat = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });

/**
 * Échelle que donne l'ajustement à l'écran de Foblex (`FitToFlow.fitToParent`) : la boîte du graphe, plus la marge
 * une fois, doit tenir dans la zone, sans dépasser `maxScale`. Calculée ici plutôt que relue sur Foblex, qui
 * n'applique la nouvelle échelle qu'après coup. Foblex mesure ses nœuds, libellés compris (D-87), mais pas les points
 * de passage, que `graph` compte aussi : ils restent en pratique dans la boîte des nœuds et des libellés.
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
 * objectifs (D-39), un lien par arc du plan sauf ceux qui vont vers un objectif. Fonction pure, sans DOM : la largeur
 * des libellés vient de `measure`, mesure réelle fournie par le composant ou estimation par défaut (D-90).
 */
export function layoutPlan(
  plan: PlanResponse,
  orientation: Orientation,
  measure: LabelMeasure = estimateLabelWidth,
): PlanGraph {
  const labelWidth = (label: string) => Math.ceil(measure(label)) + LABEL_PADDING;
  const items = indexItems(plan);
  const nodes = buildNodes(plan);
  const mainItems = new Map<string, string>([
    ...plan.steps.map((step) => [step.id, step.outputs[0]?.item.id ?? ''] as const),
    ...plan.rawResources.map((raw) => [raw.id, raw.item.id] as const),
  ]);
  const labelled = plan.edges
    .filter((edge) => nodes.has(edge.from) && nodes.has(edge.to))
    .map((edge) => {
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
  for (const edge of labelled) {
    graph.setEdge(edge.from, edge.to, { width: labelWidth(edge.label), height: LABEL_HEIGHT, labelpos: 'c' }, edge.id);
  }
  layout(graph);

  const centered = [...nodes.values()].map((node): GraphNode => {
    const center = graph.node(node.id);
    return { ...node, x: center.x - node.width / 2, y: center.y - node.height / 2 };
  });
  const routed = labelled.map((edge) => {
    const route: EdgeLabel = graph.edge({ v: edge.from, w: edge.to, name: edge.id });
    // dagre donne aussi les deux bouts, sur le bord des nœuds : Foblex part de ses connecteurs, seuls comptent les
    // points intermédiaires, dont le centre du libellé.
    const waypoints: Point[] = (route.points ?? []).slice(1, -1).map(({ x, y }) => ({ x, y }));
    const width = labelWidth(edge.label);
    const labelBox: Rect = { x: (route.x ?? 0) - width / 2, y: (route.y ?? 0) - LABEL_HEIGHT / 2, width, height: LABEL_HEIGHT };
    return { ...edge, waypoints, labelBox };
  });

  // Origine au coin de la boîte des nœuds, des libellés et des points de passage : un lien de retour peut contourner
  // les nœuds, et dagre peut décaler les nœuds pour la place des libellés.
  const boxes: Rect[] = [
    ...centered,
    ...routed.map((edge) => edge.labelBox),
    ...routed.flatMap((edge) => edge.waypoints.map((point) => ({ ...point, width: 0, height: 0 }))),
  ];
  const left = boxes.length ? Math.min(...boxes.map((box) => box.x)) : 0;
  const top = boxes.length ? Math.min(...boxes.map((box) => box.y)) : 0;
  const shift = <T extends Point>(item: T): T => ({ ...item, x: item.x - left, y: item.y - top });
  const placed = new Map(centered.map((node) => [node.id, shift(node)]));
  const labelBoxes = routed.map((edge) => shift(edge.labelBox));
  const ranks = new RankGaps([...placed.values(), ...labelBoxes], orientation);
  return {
    nodes: [...placed.values()],
    edges: routed.map((edge, index): GraphEdge => {
      const from = placed.get(edge.from);
      const to = placed.get(edge.to);
      const waypoints = edge.waypoints.map(shift);
      return {
        ...edge,
        waypoints:
          from && to
            ? withElbows(connectorPoint(from, 'out', orientation), waypoints, connectorPoint(to, 'in', orientation), ranks)
            : waypoints,
        labelBox: labelBoxes[index],
      };
    }),
    width: boxes.length ? Math.max(...boxes.map((box) => box.x + box.width)) - left : 0,
    height: boxes.length ? Math.max(...boxes.map((box) => box.y + box.height)) - top : 0,
  };
}

/** Centre du connecteur d'entrée ou de sortie d'un nœud, tel que le place `graph-node.scss`. */
function connectorPoint(node: GraphNode, side: 'in' | 'out', orientation: Orientation): Point {
  if (orientation === 'horizontal') {
    return { x: side === 'out' ? node.x + node.width : node.x, y: node.y + node.height / 2 };
  }
  return { x: node.x + node.width / 2, y: side === 'out' ? node.y + node.height : node.y };
}

/**
 * Rangs du graphe dans le sens des liens (x en horizontal, y en vertical). dagre aligne nœuds et libellés par rangs
 * séparés : les boîtes qui couvrent une même coordonnée sont celles d'un même rang.
 */
class RankGaps {
  constructor(
    private readonly boxes: readonly Rect[],
    readonly orientation: Orientation,
  ) {}

  /** Coordonnée d'un point dans le sens des rangs. */
  along(point: Point): number {
    return this.orientation === 'horizontal' ? point.x : point.y;
  }

  /**
   * Milieu de l'espace libre entre le rang de `a` et celui de `b`, dans le sens des rangs. Sans espace libre (rangs qui
   * se touchent), le milieu des deux points.
   */
  middle(a: Point, b: Point): number {
    const [from, to] = [this.along(a), this.along(b)];
    const forward = to >= from;
    const end = (value: number) => {
      const extents = this.boxes
        .map((box) => (this.orientation === 'horizontal' ? [box.x, box.x + box.width] : [box.y, box.y + box.height]))
        .filter(([low, high]) => low <= value && value <= high);
      // Un connecteur est sur le bord de son nœud : le rang s'arrête là, du côté où part le lien.
      return {
        low: Math.min(value, ...extents.map(([low]) => low)),
        high: Math.max(value, ...extents.map(([, high]) => high)),
      };
    };
    const gapStart = forward ? end(from).high : end(from).low;
    const gapEnd = forward ? end(to).low : end(to).high;
    const free = forward ? gapEnd > gapStart : gapEnd < gapStart;
    return free ? (gapStart + gapEnd) / 2 : (from + to) / 2;
  }
}

/**
 * Coudes d'un lien à angles droits (D-87). dagre relie ses points en diagonale ; laissé seul, Foblex choisirait entre
 * deux points le chemin au moins de virages, et pourrait longer la colonne des libellés d'un rang, sous ceux des
 * autres liens. Entre deux points qui ne sont pas alignés, le lien fait donc un Z dont la partie transversale passe au
 * milieu de l'espace libre entre leurs deux rangs. Renvoie les points de passage, sans les deux connecteurs.
 */
function withElbows(start: Point, waypoints: readonly Point[], end: Point, ranks: RankGaps): Point[] {
  const points = [start, ...waypoints, end];
  const route: Point[] = [];
  for (let index = 1; index < points.length; index++) {
    const [a, b] = [points[index - 1], points[index]];
    if (Math.abs(a.x - b.x) >= ALIGNED && Math.abs(a.y - b.y) >= ALIGNED) {
      const middle = ranks.middle(a, b);
      if (ranks.orientation === 'horizontal') {
        route.push({ x: middle, y: a.y }, { x: middle, y: b.y });
      } else {
        route.push({ x: a.x, y: middle }, { x: b.x, y: middle });
      }
    }
    if (index < points.length - 1) {
      route.push(b);
    }
  }
  return route;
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
