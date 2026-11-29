import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  ViewEncapsulation,
  afterNextRender,
  computed,
  inject,
  input,
  model,
  signal,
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
import { type Orientation, fitScale, layoutPlan, showMinimap } from '../plan-layout';

/** Marge autour du plan lors d'un ajustement, en pixels de l'écran. */
const FIT_PADDING = 40;
/** Un petit plan n'est pas agrandi au-delà de sa taille réelle par l'ajustement. */
const FIT_MAX_SCALE = 1;
/** Pas de déplacement au clavier, en pixels de l'écran. */
const PAN_STEP = 40;
/** Attente après le dernier changement de taille de la zone avant de réajuster : un seul recadrage par geste (D-88). */
const RESIZE_DEBOUNCE_MS = 150;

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

  /** Un tableau neuf à chaque changement : le `@for` recrée le graphe, qui se réajuste une fois rendu (D-47). */
  protected readonly graphs = computed(() => [layoutPlan(this.plan(), this.orientation())]);
  protected readonly label = computed(() => {
    const count = this.plan().steps.length;
    return `Graphe du plan, ${count} étape${count > 1 ? 's' : ''}. Le détail est dans la vue Tableau.`;
  });
  protected readonly minimap = signal(false);
  protected readonly endMarker = EFMarkerType.END_ALL_STATES;
  protected readonly never = never;

  private readonly zone = viewChild.required<ElementRef<HTMLElement>>('zone');
  private readonly canvas = viewChild(FCanvasComponent);
  private readonly zoom = viewChild(FZoomDirective);
  /** Injecteur de `f-flow`, qui fournit le `FMediator` de Foblex (absent de l'injecteur de ce composant). */
  private readonly flowInjector = viewChild(FFlowComponent, { read: Injector });

  constructor() {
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

  /** Ajuste le plan à la zone et décide de la mini-carte d'après l'échelle obtenue (D-43). */
  fit(): void {
    const canvas = this.canvas();
    if (!canvas) {
      return;
    }
    canvas.fitToScreen({ x: FIT_PADDING, y: FIT_PADDING }, false, false, FIT_MAX_SCALE);
    const zone = this.zone().nativeElement;
    const graph = this.graphs()[0];
    const size = { width: zone.clientWidth, height: zone.clientHeight };
    this.minimap.set(showMinimap(fitScale(graph, size, FIT_PADDING, FIT_MAX_SCALE)));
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

  /** Clavier sur la zone elle-même (D-45) : flèches, + / −, 0. */
  protected onKeydown(event: KeyboardEvent): void {
    // Les touches des boutons de la barre, et les raccourcis du navigateur (Ctrl + 0, Ctrl + =), ne sont pas à nous.
    if (event.target !== event.currentTarget || event.ctrlKey || event.metaKey || event.altKey) {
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
      default:
        return undefined;
    }
  }
}
