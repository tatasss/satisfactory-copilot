import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatButtonToggleGroupHarness } from '@angular/material/button-toggle/testing';
import { MatTooltip } from '@angular/material/tooltip';
import { By } from '@angular/platform-browser';

import type { PlanResponse } from '../../../../api/generated';
import { COMPUTER_PLAN, HEAVY_OIL, step, PLASTIC } from '../../../../testing/samples';
import type { Orientation } from '../plan-layout';
import { PlanGraph, canvasMoveTrigger } from './plan-graph';

@Component({
  imports: [PlanGraph],
  template: `<app-plan-graph [plan]="plan()" [(orientation)]="orientation" [(minimapHidden)]="minimapHidden" />`,
})
class PlanGraphHost {
  readonly plan = signal<PlanResponse>(COMPUTER_PLAN);
  readonly orientation = signal<Orientation>('horizontal');
  readonly minimapHidden = signal(false);
}

// Espaces insécables de fr-FR (U+00A0, U+202F).
const NO_BREAK_SPACES = new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g');
// Texte visible, nœud par nœud (Angular retire les espaces entre éléments), espaces insécables de fr-FR normalisées.
const text = (element: Element | null): string => {
  if (!element) {
    return '';
  }
  const parts: string[] = [];
  const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    parts.push(node.textContent ?? '');
  }
  return parts.join(' ').replace(NO_BREAK_SPACES, ' ').replace(/\s+/g, ' ').trim();
};

describe('PlanGraph', () => {
  let fixture: ComponentFixture<PlanGraphHost>;
  let element: HTMLElement;
  let graph: PlanGraph;

  beforeEach(async () => {
    fixture = TestBed.createComponent(PlanGraphHost);
    await fixture.whenStable();
    element = fixture.nativeElement;
    graph = fixture.debugElement.children[0].componentInstance as PlanGraph;
  });

  const nodes = () => [...element.querySelectorAll('app-graph-node')];
  const nodeWith = (content: string) => nodes().find((candidate) => text(candidate).includes(content)) ?? null;
  const zone = () => element.querySelector<HTMLElement>('.zone')!;

  it('rend un nœud par étape, ressource brute et sous-produit, sans nœud pour l’objectif', () => {
    expect(nodes()).toHaveLength(6);
    expect(nodes().filter((candidate) => text(candidate).startsWith('Ordinateur'))).toHaveLength(0);
  });

  it('montre une étape avec sa machine et son nombre exact, sa recette et son débit, et surligne l’objectif', () => {
    expect(text(nodeWith('Assembleuse'))).toBe('Assembleuse ×2,67 Circuit imprimé 20 /min');
    expect(nodeWith('Façonneuse')?.classList).toContain('objective');
    expect(nodeWith('Assembleuse')?.classList).not.toContain('objective');
  });

  it('marque une recette alternative d’un badge', () => {
    fixture.componentInstance.plan.set({
      ...COMPUTER_PLAN,
      steps: [step('Recipe_Alternate_RecycledPlastic_C', 'Plastique recyclé', 'Raffinerie', 2, 2, 100, 60, [], [{ item: PLASTIC, ratePerMinute: 60 }], true)],
      edges: [],
    });
    fixture.detectChanges();

    expect(text(nodeWith('Raffinerie'))).toBe('Raffinerie ×2 Plastique recyclé alt 60 /min');
  });

  it('montre une ressource brute et un sous-produit envoyé au Sink', () => {
    fixture.componentInstance.plan.set({
      ...COMPUTER_PLAN,
      byProducts: [{ id: `surplus:${HEAVY_OIL.id}`, item: HEAVY_OIL, ratePerMinute: 80, sinkPointsPerMinute: 4800 }],
    });
    fixture.detectChanges();

    expect(text(nodeWith('Pétrole brut'))).toBe('Pétrole brut Ressource brute 240 m³/min');
    expect(nodeWith('Pétrole brut')?.classList).toContain('raw');
    const byProduct = nodeWith('AWESOME Sink');
    expect(text(byProduct)).toBe('Sous-produit → AWESOME Sink Résidus de pétrole lourd 80 m³/min 4 800 points/min');
    expect(byProduct?.classList).toContain('byProduct');
  });

  it('libelle les liens et met en pointillés celui qui va vers un sous-produit', () => {
    const labels = [...element.querySelectorAll('.edge-label')].map((label) => text(label));

    expect(labels).toHaveLength(5);
    expect(labels).toContain('240 m³/min');
    expect(element.querySelectorAll('f-connection.by-product')).toHaveLength(1);
  });

  it('rend chaque libellé comme un nœud à la taille réservée par la mise en page, et chaque lien avec ses points de passage', () => {
    const labels = [...element.querySelectorAll<HTMLElement>('.edge-label')];

    expect(labels.map((label) => [label.classList.contains('f-node'), label.closest('f-connection')])).toEqual(
      labels.map(() => [true, null]),
    );
    expect(labels.map((label) => [Number.parseFloat(label.style.width) > 0, label.style.height])).toEqual(
      labels.map(() => [true, '20px']),
    );
    expect(element.querySelectorAll('f-connection f-connection-waypoints')).toHaveLength(5);
  });

  it('annonce le graphe et renvoie au tableau pour le détail', () => {
    expect(zone().getAttribute('aria-label')).toBe('Graphe du plan, 3 étapes. Le détail est dans la vue Tableau.');
    expect(zone().tabIndex).toBe(0);
  });

  it('montre la légende de la maquette', () => {
    expect(text(element.querySelector('app-graph-legend'))).toBe(
      'Ressource brute Machine (nombre à pleine horloge) Objectif Sous-produit → AWESOME Sink',
    );
  });

  it('zoome, dézoome et ajuste depuis la barre', async () => {
    const zoomOut = vi.spyOn(graph, 'zoomOut');
    const zoomIn = vi.spyOn(graph, 'zoomIn');
    const fit = vi.spyOn(graph, 'fit');
    const loader = TestbedHarnessEnvironment.loader(fixture);

    await (await loader.getHarness(MatButtonHarness.with({ selector: '[aria-label="Zoom arrière"]' }))).click();
    await (await loader.getHarness(MatButtonHarness.with({ selector: '[aria-label="Zoom avant"]' }))).click();
    await (await loader.getHarness(MatButtonHarness.with({ selector: '[aria-label="Ajuster à l\'écran"]' }))).click();

    expect(zoomOut).toHaveBeenCalledOnce();
    expect(zoomIn).toHaveBeenCalledOnce();
    expect(fit).toHaveBeenCalledOnce();
  });

  it('change l’orientation depuis la barre et recrée le graphe', async () => {
    const before = element.querySelector('f-flow');
    const toggle = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonToggleGroupHarness);

    await (await toggle.getToggles())[1].check();

    expect(fixture.componentInstance.orientation()).toBe('vertical');
    expect(nodes()[0].classList).toContain('vertical');
    expect(element.querySelector('f-flow')).not.toBe(before);
  });

  it('recrée le graphe à chaque nouveau plan, même identique', () => {
    const before = element.querySelector('f-flow');

    fixture.componentInstance.plan.set({ ...COMPUTER_PLAN });
    fixture.detectChanges();

    expect(element.querySelector('f-flow')).not.toBe(before);
  });

  it('pilote le graphe au clavier quand la zone a le focus', () => {
    const pan = vi.spyOn(graph, 'pan').mockImplementation(() => undefined);
    const zoomIn = vi.spyOn(graph, 'zoomIn');
    const zoomOut = vi.spyOn(graph, 'zoomOut');
    const fit = vi.spyOn(graph, 'fit');
    const press = (key: string) => {
      const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
      zone().dispatchEvent(event);
      return event.defaultPrevented;
    };

    expect(press('ArrowLeft')).toBe(true);
    press('ArrowRight');
    press('ArrowUp');
    press('ArrowDown');
    press('+');
    press('-');
    press('0');
    expect(press('a')).toBe(false);

    expect(pan.mock.calls).toEqual([[-40, 0], [40, 0], [0, -40], [0, 40]]);
    expect(zoomIn).toHaveBeenCalledOnce();
    expect(zoomOut).toHaveBeenCalledOnce();
    expect(fit).toHaveBeenCalledOnce();
  });

  it('laisse les raccourcis du navigateur, comme Ctrl + 0', () => {
    const fit = vi.spyOn(graph, 'fit');
    const event = new KeyboardEvent('keydown', { key: '0', ctrlKey: true, bubbles: true, cancelable: true });

    zone().dispatchEvent(event);

    expect(fit).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(false);
  });

  it('laisse les touches aux boutons de la barre', () => {
    const pan = vi.spyOn(graph, 'pan').mockImplementation(() => undefined);

    element.querySelector('app-graph-toolbar button')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowLeft', bubbles: true }));

    expect(pan).not.toHaveBeenCalled();
  });

  it('montre la mini-carte seulement quand l’ajustement réduit le plan sous l’échelle 0,6', () => {
    const resize = (width: number, height: number) => {
      Object.defineProperty(zone(), 'clientWidth', { configurable: true, value: width });
      Object.defineProperty(zone(), 'clientHeight', { configurable: true, value: height });
    };

    resize(4000, 4000);
    graph.fit();
    fixture.detectChanges();
    expect(element.querySelector('f-minimap')).toBeNull();

    resize(200, 200);
    graph.fit();
    fixture.detectChanges();
    expect(element.querySelector('f-minimap')).not.toBeNull();
  });
});

describe('PlanGraph et la mini-carte masquable (D-91)', () => {
  let fixture: ComponentFixture<PlanGraphHost>;
  let element: HTMLElement;
  let graph: PlanGraph;
  const zone = () => element.querySelector<HTMLElement>('.zone')!;
  const minimap = () => element.querySelector('f-minimap');
  const toggle = () => element.querySelector<HTMLButtonElement>('app-graph-toolbar button.minimap-toggle');

  beforeEach(async () => {
    fixture = TestBed.createComponent(PlanGraphHost);
    await fixture.whenStable();
    element = fixture.nativeElement;
    graph = fixture.debugElement.children[0].componentInstance as PlanGraph;
  });

  /** Ajuste le plan à une zone de cette taille : 200 × 200 propose la mini-carte, 4000 × 4000 non. */
  function fitTo(size: number) {
    Object.defineProperty(zone(), 'clientWidth', { configurable: true, value: size });
    Object.defineProperty(zone(), 'clientHeight', { configurable: true, value: size });
    graph.fit();
    fixture.detectChanges();
  }

  const press = (key: string) => {
    zone().dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    fixture.detectChanges();
  };

  const tooltip = () =>
    fixture.debugElement.query(By.css('app-graph-toolbar button.minimap-toggle')).injector.get(MatTooltip).message;

  it('garde le bouton de la mini-carte, inactif mais focalisable, quand elle n’est pas proposée (D-93)', () => {
    fitTo(4000);

    expect(toggle()).not.toBeNull();
    expect(toggle()!.disabled).toBe(false);
    expect(toggle()!.getAttribute('aria-disabled')).toBe('true');
    expect(tooltip()).toBe("Mini-carte proposée quand le plan ne tient pas à l'écran");
  });

  it('ignore un clic sur le bouton de la mini-carte quand elle n’est pas proposée (D-93)', () => {
    fitTo(4000);

    toggle()!.click();
    fixture.detectChanges();

    expect(fixture.componentInstance.minimapHidden()).toBe(false);
  });

  it('rend le bouton actif, avec son infobulle habituelle, quand la mini-carte est proposée', () => {
    fitTo(200);

    expect(toggle()!.getAttribute('aria-disabled')).toBeNull();
    expect(tooltip()).toBe('Mini-carte (m)');
  });

  it('annonce le choix « masquée » même quand la mini-carte n’est pas proposée (D-93)', () => {
    fitTo(200);
    toggle()!.click();
    fixture.detectChanges();

    fitTo(4000);

    expect(toggle()!.getAttribute('aria-pressed')).toBe('false');
  });

  it('annonce le choix « affichée » sur le bouton inactif : aria-pressed est le choix de l’utilisateur (D-93)', () => {
    fitTo(4000);

    expect(minimap()).toBeNull();
    expect(toggle()!.getAttribute('aria-pressed')).toBe('true');
  });

  it('n’annonce pas de raccourci sur le bouton, où la touche m n’agit pas (revue Dylan Dog de D-93)', () => {
    fitTo(200);

    expect(toggle()!.hasAttribute('aria-keyshortcuts')).toBe(false);
  });

  it('garde le focus sur le bouton quand un réajustement retire la mini-carte (D-93)', () => {
    fitTo(200);
    toggle()!.focus();

    fitTo(4000);

    expect(document.activeElement).toBe(toggle());
  });

  it('masque puis réaffiche la mini-carte depuis la barre, son état annoncé par aria-pressed', () => {
    fitTo(200);
    expect(minimap()).not.toBeNull();
    expect([toggle()?.getAttribute('aria-label'), toggle()?.getAttribute('aria-pressed')]).toEqual(['Mini-carte', 'true']);

    toggle()!.click();
    fixture.detectChanges();
    expect(minimap()).toBeNull();
    expect(fixture.componentInstance.minimapHidden()).toBe(true);
    // Libellé fixe d'un bouton bascule : seul `aria-pressed` porte l'état (WAI-ARIA).
    expect([toggle()?.getAttribute('aria-label'), toggle()?.getAttribute('aria-pressed')]).toEqual(['Mini-carte', 'false']);

    toggle()!.click();
    fixture.detectChanges();
    expect(minimap()).not.toBeNull();
    expect(fixture.componentInstance.minimapHidden()).toBe(false);
  });

  it('ne réajuste pas le plan quand la mini-carte est masquée ou réaffichée', () => {
    fitTo(200);
    const fit = vi.spyOn(graph, 'fit');

    toggle()!.click();
    toggle()!.click();
    press('m');

    expect(fit).not.toHaveBeenCalled();
  });

  it('garde la mini-carte masquée au plan suivant et après une bascule d’orientation', async () => {
    fitTo(200);
    toggle()!.click();
    fixture.detectChanges();

    fixture.componentInstance.plan.set({ ...COMPUTER_PLAN });
    fixture.componentInstance.orientation.set('vertical');
    await fixture.whenStable();
    fitTo(200);

    expect(minimap()).toBeNull();
    expect(toggle()?.getAttribute('aria-pressed')).toBe('false');
  });

  it('bascule la mini-carte avec la touche m quand la zone a le focus', () => {
    fitTo(200);

    press('m');
    expect(minimap()).toBeNull();
    press('M');
    expect(minimap()).not.toBeNull();
  });

  it('ignore la touche m maintenue, qui ferait clignoter la mini-carte', () => {
    fitTo(200);

    press('m');
    zone().dispatchEvent(new KeyboardEvent('keydown', { key: 'm', repeat: true, bubbles: true, cancelable: true }));
    fixture.detectChanges();

    expect(minimap()).toBeNull();
  });

  it('ignore la touche m quand la mini-carte n’est pas proposée', () => {
    fitTo(4000);

    press('m');

    expect(fixture.componentInstance.minimapHidden()).toBe(false);
  });
});

/** Doublure de `ResizeObserver` qu'un test déclenche à la main, pour les éléments qu'elle observe. */
class ManualResizeObserver implements ResizeObserver {
  static readonly instances: ManualResizeObserver[] = [];
  private readonly targets = new Set<Element>();
  disconnected = false;

  constructor(private readonly callback: ResizeObserverCallback) {
    ManualResizeObserver.instances.push(this);
  }

  /** Signale à chaque observateur de `target` sa nouvelle taille. */
  static resize(target: Element, width: number, height: number): void {
    for (const observer of ManualResizeObserver.instances.filter((candidate) => candidate.targets.has(target))) {
      const entry = { target, contentRect: { width, height } as DOMRectReadOnly } as ResizeObserverEntry;
      observer.callback([entry], observer);
    }
  }

  observe(target: Element): void {
    this.targets.add(target);
  }

  unobserve(target: Element): void {
    this.targets.delete(target);
  }

  disconnect(): void {
    this.targets.clear();
    this.disconnected = true;
  }
}

describe('PlanGraph au redimensionnement de la zone (D-88)', () => {
  let fixture: ComponentFixture<PlanGraphHost>;
  let graph: PlanGraph;
  let fit: ReturnType<typeof vi.spyOn>;
  const zone = () => fixture.nativeElement.querySelector('.zone') as HTMLElement;

  beforeEach(async () => {
    ManualResizeObserver.instances.length = 0;
    vi.stubGlobal('ResizeObserver', ManualResizeObserver);
    fixture = TestBed.createComponent(PlanGraphHost);
    await fixture.whenStable();
    graph = fixture.debugElement.children[0].componentInstance as PlanGraph;
    fit = vi.spyOn(graph, 'fit');
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('ne réajuste pas au premier signal, que le rendu du graphe couvre déjà', () => {
    ManualResizeObserver.resize(zone(), 1000, 480);
    vi.advanceTimersByTime(1000);

    expect(fit).not.toHaveBeenCalled();
  });

  it('réajuste une seule fois, après un court délai, quand la zone change de taille', () => {
    ManualResizeObserver.resize(zone(), 1000, 480);
    ManualResizeObserver.resize(zone(), 900, 480);
    ManualResizeObserver.resize(zone(), 800, 480);
    ManualResizeObserver.resize(zone(), 500, 360);

    vi.advanceTimersByTime(100);
    expect(fit).not.toHaveBeenCalled();
    vi.advanceTimersByTime(100);
    expect(fit).toHaveBeenCalledOnce();
  });

  it('ne réajuste pas une zone de taille nulle, et réajuste quand elle retrouve une taille', () => {
    ManualResizeObserver.resize(zone(), 1000, 480);
    ManualResizeObserver.resize(zone(), 0, 480);
    vi.advanceTimersByTime(1000);
    expect(fit).not.toHaveBeenCalled();

    ManualResizeObserver.resize(zone(), 1000, 480);
    vi.advanceTimersByTime(1000);
    expect(fit).toHaveBeenCalledOnce();
  });

  it('ne réajuste pas quand la taille signalée ne change pas', () => {
    ManualResizeObserver.resize(zone(), 1000, 480);
    ManualResizeObserver.resize(zone(), 1000, 480);
    vi.advanceTimersByTime(1000);

    expect(fit).not.toHaveBeenCalled();
  });

  it('cesse d’observer la zone et annule le réajustement prévu quand le graphe disparaît', () => {
    ManualResizeObserver.resize(zone(), 1000, 480);
    ManualResizeObserver.resize(zone(), 600, 480);
    const target = zone();

    fixture.destroy();
    vi.advanceTimersByTime(1000);

    expect(fit).not.toHaveBeenCalled();
    ManualResizeObserver.resize(target, 400, 480);
    vi.advanceTimersByTime(1000);
    expect(fit).not.toHaveBeenCalled();
  });
});

/** Doublure de `document.fonts` (absent de jsdom) : police chargée ou non, chargement résolu à la main. */
function stubFonts(loaded: boolean) {
  let settle: { resolve: (faces: FontFace[]) => void; reject: (error: unknown) => void } | undefined;
  const fonts = {
    check: vi.fn(() => loaded),
    load: vi.fn(() => new Promise<FontFace[]>((resolve, reject) => (settle = { resolve, reject }))),
  };
  Object.defineProperty(document, 'fonts', { configurable: true, value: fonts });
  return {
    fonts,
    loaded: (faces: FontFace[]) => {
      loaded = true;
      settle?.resolve(faces);
    },
    failed: () => settle?.reject(new Error('réseau')),
  };
}

describe('PlanGraph et la police des libellés (D-90)', () => {
  let fixture: ComponentFixture<PlanGraphHost>;
  let measureText: ReturnType<typeof vi.fn>;
  const labelWidths = () =>
    [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLElement>('.edge-label')].map((label) => [
      label.textContent,
      label.style.width,
    ]);
  const flow = () => (fixture.nativeElement as HTMLElement).querySelector('f-flow');

  beforeEach(() => {
    // 5 px par caractère : distinct de l'estimation de 7 px.
    measureText = vi.fn((text: string) => ({ width: text.length * 5 }) as TextMetrics);
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
      font: '',
      measureText,
    } as unknown as CanvasRenderingContext2D);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    Reflect.deleteProperty(document, 'fonts');
  });

  async function render() {
    fixture = TestBed.createComponent(PlanGraphHost);
    await fixture.whenStable();
  }

  /** Laisse passer la fin du chargement de la police (promesse), puis le rendu qui suit. */
  async function settle() {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  it('réserve à chaque libellé la largeur mesurée de son texte, plus la marge', async () => {
    stubFonts(true);
    await render();

    expect(labelWidths()).toEqual(
      labelWidths().map(([label]) => [label, `${(label ?? '').length * 5 + 12}px`]),
    );
  });

  it('ne recharge rien ni ne recrée le graphe quand la police est déjà là', async () => {
    const { fonts } = stubFonts(true);
    await render();

    expect(fonts.check).toHaveBeenCalled();
    expect(fonts.load).not.toHaveBeenCalled();
  });

  it('charge la police des libellés, puis remesure et recrée le graphe une fois', async () => {
    const { fonts, loaded } = stubFonts(false);
    await render();
    const before = flow();
    const calls = measureText.mock.calls.length;

    expect(fonts.load).toHaveBeenCalledOnce();
    loaded([{} as FontFace]);
    await settle();

    expect(flow()).not.toBe(before);
    expect(measureText.mock.calls.length).toBeGreaterThan(calls);
    expect(fonts.load).toHaveBeenCalledOnce();
  });

  it('ne demande la police qu’une fois tant que son chargement est en cours', async () => {
    const { fonts } = stubFonts(false);
    await render();

    fixture.componentInstance.orientation.set('vertical');
    await fixture.whenStable();

    expect(fonts.load).toHaveBeenCalledOnce();
  });

  it('ne recharge pas sans fin une police que le navigateur dit toujours absente après son chargement', async () => {
    const { fonts, loaded } = stubFonts(false);
    await render();

    loaded([{} as FontFace]);
    fonts.check.mockReturnValue(false);
    await settle();

    expect(fonts.load).toHaveBeenCalledOnce();
  });

  it('redemande la police au plan suivant après un échec de chargement', async () => {
    const { fonts, failed } = stubFonts(false);
    await render();

    failed();
    await settle();
    fixture.componentInstance.orientation.set('vertical');
    await fixture.whenStable();

    expect(fonts.load).toHaveBeenCalledTimes(2);
  });

  it('garde le graphe quand la police ne charge pas', async () => {
    const { failed } = stubFonts(false);
    await render();
    const before = flow();

    failed();
    await settle();

    expect(flow()).toBe(before);
  });

  it('garde le graphe quand le chargement ne trouve aucune police à charger', async () => {
    const { fonts, loaded } = stubFonts(false);
    await render();
    const before = flow();

    loaded([]);
    await settle();

    expect(flow()).toBe(before);
    expect(fonts.load).toHaveBeenCalledOnce();
  });
});

describe('canvasMoveTrigger', () => {
  it('laisse glisser le fond à la souris, bouton principal', () => {
    expect(canvasMoveTrigger(new MouseEvent('mousedown', { buttons: 1 }))).toBe(true);
    expect(canvasMoveTrigger(new MouseEvent('mousedown', { buttons: 2 }))).toBe(false);
  });

  it('laisse un doigt faire défiler la page', () => {
    expect(canvasMoveTrigger(new TouchEvent('touchstart'))).toBe(false);
  });
});
