import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  ViewEncapsulation,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  model,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import {
  EFMarkerType,
  FCanvasComponent,
  FFlowComponent,
  FFlowModule,
  FMediator,
  FZoomDirective,
  ScrollCanvasRequest,
  primaryButtonEventTrigger,
  provideFFlow,
  withControlScheme,
  withInitialView,
} from '@foblex/flow';

import type { PlanResponse } from '../../../../api/generated';
import { GraphLegend } from '../graph-legend/graph-legend';
import { GraphNode } from '../graph-node/graph-node';
import { GraphToolbar } from '../graph-toolbar/graph-toolbar';
import { type Orientation, type PlanGraph as LaidOutGraph, fitScale, layoutPlan, showMinimap } from '../plan-layout';
import { type LabelMeasurer, createLabelMeasure } from './label-measure';

/** Marge autour du plan lors d'un ajustement, en pixels de l'écran. */
const FIT_PADDING = 40;
/** Un petit plan n'est pas agrandi au-delà de sa taille réelle par l'ajustement. */
const FIT_MAX_SCALE = 1;
/** Pas de déplacement au clavier, en pixels de l'écran. */
const PAN_STEP = 40;
/** Attente après le dernier changement de taille de la zone avant de réajuster : un seul recadrage par geste (D-88). */
const RESIZE_DEBOUNCE_MS = 150;
/**
 * Attente maximale de la police des libellés avant de rendre le graphe (D-104). Passé ce délai, il est mesuré avec la
 * police de secours et n'est plus recréé : une police arrivée plus tard sert au plan suivant.
 */
const FONT_WAIT_MS = 1000;

const never = () => false;

/**
 * Déclencheur du glisser du fond : la souris seulement. Un doigt fait défiler la page (D-45) ; le pincement, géré à
 * part par Foblex, zoome toujours.
 */
export function canvasMoveTrigger(event: Event): boolean {
  const touch = typeof TouchEvent !== 'undefined' && event instanceof TouchEvent;
  return !touch && primaryButtonEventTrigger(event as MouseEvent);
}

/**
 * Vue Graphe du plan (D-38 à D-47), en lecture seule. Foblex Flow rend les nœuds aux positions calculées par
 * `layoutPlan` ; la molette seule fait défiler la page, Ctrl + molette et le pincement zooment (D-45). Le graphe est
 * recréé, puis ajusté à l'écran, à chaque nouveau plan et à chaque bascule d'orientation (D-47).
 */
@Component({
  selector: 'app-plan-graph',
  imports: [FFlowModule, GraphLegend, GraphNode, GraphToolbar],
  providers: [
    provideFFlow(
      withControlScheme({
        nodeMove: never,
        createConnection: never,
        reassignConnection: never,
        selection: never,
        nodeResize: never,
        nodeRotate: never,
        canvasMove: canvasMoveTrigger,
        scrollPan: false,
        zoom: (event) => event instanceof WheelEvent && (event.ctrlKey || event.metaKey),
      }),
      // Graphe masqué jusqu'à son premier ajustement : pas de saut depuis l'échelle 1.
      withInitialView(),
    ),
  ],
  templateUrl: './plan-graph.html',
  styleUrl: './plan-graph.scss',
  // Les chemins, marqueurs et la mini-carte de Foblex sont hors de portée des styles encapsulés ; le SCSS est préfixé
  // par `app-plan-graph`.
  encapsulation: ViewEncapsulation.None,
})
export class PlanGraph {
  readonly plan = input.required<PlanResponse>();
  readonly orientation = model<Orientation>('horizontal');
  /** La mini-carte est masquée par l'utilisateur ; choix gardé d'un plan à l'autre par la vue (D-91). */
  readonly minimapHidden = model(false);

  private readonly host: HTMLElement = inject(ElementRef).nativeElement;
  /** Entrées de la mise en page : un objet neuf à chaque nouveau plan ou changement d'orientation. */
  private readonly inputs = computed(() => ({ plan: this.plan(), orientation: this.orientation() }));
  /**
   * Entrées dont l'attente de la police est terminée (police arrivée, délai écoulé ou échec, D-104). De nouvelles
   * entrées sont un autre objet : la police est alors redemandée si elle manque encore, un échec est donc retenté.
   */
  private readonly fontSettled = signal<object | undefined>(undefined);
  /**
   * Mesure des libellés, recréée (donc son cache vidé) à chaque nouvelles entrées et quand l'attente de la police se
   * termine : une police arrivée après le délai sert à la mise en page suivante, sans toucher au graphe affiché (D-104).
   */
  private readonly measurer = computed(() => {
    this.inputs();
    this.fontSettled();
    return this.measureLabels();
  });
  private readonly layout = computed(() => layoutPlan(this.plan(), this.orientation(), this.measurer().measure));
  /** Police et texte des libellés à attendre avant de rendre le graphe ; absent s'il n'y a rien à attendre. */
  private readonly fontWait = computed(() =>
    this.fontSettled() === this.inputs() ? undefined : this.missingFont(this.measurer().font, this.layout()),
  );

  /**
   * Un tableau neuf à chaque changement : le `@for` recrée le graphe, qui se réajuste une fois rendu (D-47). Vide tant
   * que la police des libellés est attendue (D-104) : la zone, elle, reste dans le DOM avec sa taille.
   */
  protected readonly graphs = computed(() => (this.fontWait() ? [] : [this.layout()]));
  protected readonly label = computed(() => {
    const count = this.plan().steps.length;
    return `Graphe du plan, ${count} étape${count > 1 ? 's' : ''}. Le détail est dans la vue Tableau.`;
  });
  /** L'ajustement a réduit le plan sous le seuil : la mini-carte est proposée (D-43). */
  protected readonly minimapOffered = signal(false);
  /** Mini-carte affichée : proposée et pas masquée (D-91). */
  protected readonly minimap = computed(() => this.minimapOffered() && !this.minimapHidden());
  protected readonly endMarker = EFMarkerType.END_ALL_STATES;
  protected readonly never = never;

  private readonly zone = viewChild.required<ElementRef<HTMLElement>>('zone');
  private readonly canvas = viewChild(FCanvasComponent);
  private readonly zoom = viewChild(FZoomDirective);
  /** Injecteur de `f-flow`, qui fournit le `FMediator` de Foblex (absent de l'injecteur de ce composant). */
  private readonly flowInjector = viewChild(FFlowComponent, { read: Injector });

  constructor() {
    effect((onCleanup) => this.awaitLabelFont(this.fontWait(), onCleanup));
    // Réajustement quand la zone change de taille (D-88) : fenêtre redimensionnée, passage en écran étroit, rotation.
    // Le premier signal donne la taille initiale, déjà couverte par l'ajustement au rendu (D-47).
    let last: { width: number; height: number } | undefined;
    let pending: ReturnType<typeof setTimeout> | undefined;
    let observer: ResizeObserver | undefined;
    afterNextRender(() => {
      observer = new ResizeObserver(([entry]) => {
        const size = { width: Math.round(entry.contentRect.width), height: Math.round(entry.contentRect.height) };
        const changed = last !== undefined && (size.width !== last.width || size.height !== last.height);
        last = size;
        // Une zone de taille nulle mettrait l'échelle de Foblex à 0, d'où aucun ajustement ne revient (revue Dylan Dog).
        if (size.width === 0 || size.height === 0) {
          clearTimeout(pending);
          return;
        }
        if (changed) {
          clearTimeout(pending);
          pending = setTimeout(() => this.fit(), RESIZE_DEBOUNCE_MS);
        }
      });
      observer.observe(this.zone().nativeElement);
    });
    inject(DestroyRef).onDestroy(() => {
      observer?.disconnect();
      clearTimeout(pending);
    });
  }

  /**
   * Mesure des libellés (D-90) : une sonde `.edge-label`, posée le temps de lire son style calculé dans l'hôte, où
   * s'appliquent les styles du composant.
   */
  private measureLabels(): LabelMeasurer {
    const probe = document.createElement('span');
    probe.className = 'edge-label';
    this.host.append(probe);
    try {
      return createLabelMeasure(probe);
    } finally {
      probe.remove();
    }
  }

  /**
   * La police des libellés, et leur texte, si elle n'est pas encore chargée : mesurés avec une police de secours, les
   * libellés auraient une mauvaise largeur. Rien à attendre sans `document.fonts` (jsdom), sans police (pas de canvas)
   * ni libellé, ou si le navigateur ne sait pas lire la police (l'estimation reste).
   */
  private missingFont(font: string, graph: LaidOutGraph): { font: string; text: string } | undefined {
    const text = graph.edges.map((edge) => edge.label).join(' ');
    if (!font || !text || !('fonts' in document)) {
      return undefined;
    }
    try {
      return document.fonts.check(font, text) ? undefined : { font, text };
    } catch {
      return undefined;
    }
  }

  /**
   * Charge la police attendue, puis termine l'attente des entrées de mise en page actuelles : à son arrivée, à
   * l'échec du chargement ou au bout de `FONT_WAIT_MS`, au premier des trois. Un plan qui change pendant l'attente
   * l'abandonne (`onCleanup`) : un chargement périmé ne doit pas rendre l'ancien plan (D-104).
   */
  private awaitLabelFont(wait: { font: string; text: string } | undefined, onCleanup: (cleanup: () => void) => void): void {
    if (!wait) {
      return;
    }
    const inputs = untracked(this.inputs);
    let abandoned = false;
    const settle = () => {
      if (!abandoned) {
        this.fontSettled.set(inputs);
      }
    };
    const timer = setTimeout(settle, FONT_WAIT_MS);
    onCleanup(() => {
      abandoned = true;
      clearTimeout(timer);
    });
    document.fonts.load(wait.font, wait.text).then(settle, settle);
  }

  /** Ajuste le plan à la zone et décide de la mini-carte d'après l'échelle obtenue (D-43). */
  fit(): void {
    const canvas = this.canvas();
    if (!canvas) {
      return;
    }
    canvas.fitToScreen({ x: FIT_PADDING, y: FIT_PADDING }, false, false, FIT_MAX_SCALE);
    const zone = this.zone().nativeElement;
    const graph = this.layout();
    const size = { width: zone.clientWidth, height: zone.clientHeight };
    this.minimapOffered.set(showMinimap(fitScale(graph, size, FIT_PADDING, FIT_MAX_SCALE)));
  }

  /** Masque ou réaffiche la mini-carte, sans réajuster : elle est posée sur le graphe (D-91). */
  toggleMinimap(): void {
    if (this.minimapOffered()) {
      this.minimapHidden.update((hidden) => !hidden);
    }
  }

  zoomIn(): void {
    this.zoom()?.zoomIn();
  }

  zoomOut(): void {
    this.zoom()?.zoomOut();
  }

  /** Fait défiler la vue de (x, y) pixels de l'écran : x > 0 montre ce qui est à droite, y > 0 ce qui est en bas. */
  pan(x: number, y: number): void {
    this.flowInjector()?.get(FMediator).execute(new ScrollCanvasRequest({ x, y }));
  }

  /** Clavier sur la zone elle-même (D-45) : flèches, + / −, 0, et m pour la mini-carte (D-91). */
  protected onKeydown(event: KeyboardEvent): void {
    // Les touches des boutons de la barre, et les raccourcis du navigateur (Ctrl + 0, Ctrl + =), ne sont pas à nous.
    if (event.target !== event.currentTarget || event.ctrlKey || event.metaKey || event.altKey) {
      return;
    }
    // Une bascule maintenue ferait clignoter la mini-carte ; le zoom et le déplacement, eux, se répètent.
    if (event.repeat && event.key.toLowerCase() === 'm') {
      return;
    }
    const action = this.keyAction(event.key);
    if (action) {
      event.preventDefault();
      action();
    }
  }

  private keyAction(key: string): (() => void) | undefined {
    switch (key) {
      case 'ArrowLeft':
        return () => this.pan(-PAN_STEP, 0);
      case 'ArrowRight':
        return () => this.pan(PAN_STEP, 0);
      case 'ArrowUp':
        return () => this.pan(0, -PAN_STEP);
      case 'ArrowDown':
        return () => this.pan(0, PAN_STEP);
      case '+':
      case '=':
        return () => this.zoomIn();
      case '-':
        return () => this.zoomOut();
      case '0':
        return () => this.fit();
      case 'm':
      case 'M':
        return this.minimapOffered() ? () => this.toggleMinimap() : undefined;
      default:
        return undefined;
    }
  }
}
