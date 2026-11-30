import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatButtonToggleGroupHarness } from '@angular/material/button-toggle/testing';
import { MatTableHarness } from '@angular/material/table/testing';

import type { ByProductDto, PlanResponse } from '../../api/generated';
import type { Problem } from '../../api/problem';
import { UNAVAILABLE_DETAIL } from '../../api/problem';
import {
  COMPUTER_PLAN,
  HEAVY_OIL,
  MAXIMISED_PLAN,
  PARTIAL_PROBLEM,
  PLASTIC,
  UNBOUNDED,
  UNREACHABLE_PROBLEM,
  ZERO_PROBLEM,
} from '../../testing/samples';
import { ByproductAlerts } from './byproduct-alerts/byproduct-alerts';
import { PlanProblem } from './plan-problem/plan-problem';
import { PlanView } from './plan-view/plan-view';
import { SummaryCards } from './summary-cards/summary-cards';

// Les espaces insécables de fr-FR sont normalisés pour la lisibilité des attentes.
const NO_BREAK_SPACES = new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g');
// Texte visible, nœud par nœud : Angular retire les espaces entre éléments, textContent les collerait.
const text = (element: Element | null): string => {
  if (!element) {
    return '';
  }
  const parts: string[] = [];
  const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    parts.push(node.textContent ?? '');
  }
  return parts.join(' ').replace(NO_BREAK_SPACES, ' ').replace(/\s+/g, ' ').replace(/ ([.,)])/g, '$1').trim();
};

describe('SummaryCards', () => {
  const render = (plan: PlanResponse) => {
    const fixture = TestBed.createComponent(SummaryCards);
    fixture.componentRef.setInput('plan', plan);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  };

  it('affiche machines, puissance, ressources brutes et sous-produits du plan', () => {
    const element = render(COMPUTER_PLAN);

    expect(text(element.querySelector('.card.machines'))).toBe('Machines 26 24,67 à pleine horloge');
    expect(text(element.querySelector('.card.power'))).toBe('Puissance ≈ 438 MW à l’horloge proposée');
    expect(text(element.querySelector('.card.raw'))).toBe('Ressources brutes 120 /min Minerai de cuivre 240 m³/min Pétrole brut');
    expect(text(element.querySelector('.card.byproducts'))).toBe('Sous-produits 1 Résidus de pétrole lourd');
  });

  it('affiche un intervalle de puissance pour une machine à puissance variable', () => {
    const element = render({
      ...COMPUTER_PLAN,
      summary: { ...COMPUTER_PLAN.summary, powerMW: { ...COMPUTER_PLAN.summary.powerMW, clocked: { min: 400, max: 520 } } },
    });

    expect(text(element.querySelector('.card.power .value'))).toBe('400 – 520 MW');
  });

  it('n’affiche pas de carte de débit maximal en débit fixe', () => {
    expect(render(COMPUTER_PLAN).querySelector('.card.maximum')).toBeNull();
  });

  it('affiche en tête le débit maximal obtenu et les goulots d’un plan maximisé (D-80)', () => {
    const element = render(MAXIMISED_PLAN);

    expect(element.querySelector('.card')?.classList).toContain('maximum');
    expect(text(element.querySelector('.card.maximum .label'))).toBe('Débit maximal');
    expect(text(element.querySelector('.card.maximum .value'))).toBe('5,25 /min');
    expect(text(element.querySelector('.card.maximum .target'))).toBe('Ordinateur');
    expect(text(element.querySelector('.card.maximum .bottlenecks'))).toBe(
      'limité par Pétrole brut (plafond atteint), Résidus de pétrole lourd (surplus interdit)',
    );
  });

  it('garde des chiffres significatifs pour un débit maximal très petit', () => {
    const element = render({
      ...MAXIMISED_PLAN,
      targets: [{ ...MAXIMISED_PLAN.targets[0], ratePerMinute: 0.000123 }],
      bottlenecks: [],
    });

    expect(text(element.querySelector('.card.maximum .value'))).toBe('0,00012 /min');
    expect(element.querySelector('.card.maximum .bottlenecks')).toBeNull();
  });
});

describe('ByproductAlerts', () => {
  const render = (byProducts: ByProductDto[]) => {
    const fixture = TestBed.createComponent(ByproductAlerts);
    fixture.componentRef.setInput('byProducts', byProducts);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  };

  it('n’affiche aucune alerte sans sous-produit', () => {
    expect(render([]).querySelectorAll('.alert')).toHaveLength(0);
  });

  it('affiche une alerte par sous-produit envoyé à l’AWESOME Sink', () => {
    const element = render([
      { id: 'surplus:Desc_HeavyOilResidue_C', item: HEAVY_OIL, ratePerMinute: 80, sinkPointsPerMinute: 0 },
      { id: 'surplus:Desc_Plastic_C', item: PLASTIC, ratePerMinute: 10, sinkPointsPerMinute: 750 },
    ]);

    const alerts = [...element.querySelectorAll('.alert .text')].map(text);
    expect(alerts).toEqual([
      '80 m³/min de Résidus de pétrole lourd partent à l’AWESOME Sink.',
      '10 /min de Plastique partent à l’AWESOME Sink (750 points/min).',
    ]);
  });
});

@Component({
  imports: [PlanView],
  template: `<app-plan-view [plan]="plan()" [title]="'5 Ordinateur(s) /min'" [busy]="busy()" />`,
})
class PlanViewHost {
  readonly plan = signal<PlanResponse>(COMPUTER_PLAN);
  readonly busy = signal(false);
}

describe('PlanView', () => {
  let fixture: ComponentFixture<PlanViewHost>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(PlanViewHost);
    await fixture.whenStable();
  });

  const toggles = async () =>
    (await TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonToggleGroupHarness.with({ selector: '.header mat-button-toggle-group' }))).getToggles();
  const showTable = async () => (await toggles())[1].check();

  it('titre le plan avec l’objectif soumis', () => {
    expect(text(fixture.nativeElement.querySelector('h2'))).toBe('Plan de production · 5 Ordinateur(s) /min');
  });

  it('montre le tableau des étapes dans l’ordre de la réponse, avec le total', async () => {
    await showTable();
    const table = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatTableHarness);
    const rows = await table.getCellTextByIndex();
    const footer = await (await table.getFooterRows())[0].getCellTextByIndex();

    expect(rows).toEqual([
      ['Façonneuse', 'Ordinateur', '2', '100 %', '5 /min', '110 MW'],
      ['Assembleuse', 'Circuit imprimé', '3', '88,9 %', '20 /min', '40 MW'],
      ['Raffinerie', 'Plastique', '8', '100 %', '160 /min', '240 MW'],
    ]);
    expect(footer.map(cell => cell.replace(NO_BREAK_SPACES, ' '))).toEqual(['Total', '', '26', '', '', '≈ 438 MW']);
  });

  it('marque une recette alternative d’un badge', async () => {
    await showTable();
    fixture.componentInstance.plan.set({
      ...COMPUTER_PLAN,
      steps: [{ ...COMPUTER_PLAN.steps[0], recipe: { ...COMPUTER_PLAN.steps[0].recipe, alternate: true } }],
    });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelectorAll('.alt-badge')).toHaveLength(1);
  });

  it('s’ouvre sur le graphe, bascule vers le tableau puis revient au graphe', async () => {
    const [graph, table] = await toggles();
    expect(await graph.isChecked()).toBe(true);
    expect(fixture.nativeElement.querySelector('app-plan-graph')).not.toBeNull();

    await table.check();
    expect(fixture.nativeElement.querySelector('app-plan-graph')).toBeNull();
    expect(fixture.nativeElement.querySelector('table')).not.toBeNull();

    await graph.check();
    expect(fixture.nativeElement.querySelector('app-plan-graph')).not.toBeNull();
  });

  it('garde l’orientation du graphe au passage par le tableau', async () => {
    const orientation = await TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatButtonToggleGroupHarness.with({ selector: 'app-graph-toolbar mat-button-toggle-group' }),
    );
    await (await orientation.getToggles())[1].check();

    await showTable();
    await (await toggles())[0].check();

    const vertical = await TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatButtonToggleGroupHarness.with({ selector: 'app-graph-toolbar mat-button-toggle-group' }),
    );
    expect(await (await vertical.getToggles())[1].isChecked()).toBe(true);
  });

  it('montre une barre de progression et atténue le plan pendant un calcul', () => {
    fixture.componentInstance.busy.set(true);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('mat-progress-bar')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('.content.busy')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[aria-busy="true"]')).not.toBeNull();
  });
});

describe('PlanProblem', () => {
  const render = (problem: Problem) => {
    const fixture = TestBed.createComponent(PlanProblem);
    fixture.componentRef.setInput('problem', problem);
    fixture.detectChanges();
    return fixture;
  };

  it('montre le detail d’une requête refusée', () => {
    const element: HTMLElement = render({ kind: 'refused', detail: 'Item inconnu : X.' }).nativeElement;

    expect(text(element)).toContain('Item inconnu : X.');
  });

  it('liste les objectifs inatteignables et les sources manquantes', () => {
    const element: HTMLElement = render({ kind: 'infeasible', detail: UNREACHABLE_PROBLEM.detail!, infeasible: UNREACHABLE_PROBLEM }).nativeElement;

    expect(text(element)).toContain('Ordinateur n’est pas productible au palier 9.');
    expect(text(element)).toContain('Objectifs inatteignables : Ordinateur');
    expect(text(element)).toContain('Sources manquantes : Pétrole brut');
  });

  it('explique les goulots d’un plan impossible', () => {
    const element: HTMLElement = render({ kind: 'infeasible', detail: ZERO_PROBLEM.detail!, infeasible: ZERO_PROBLEM }).nativeElement;

    expect(text(element)).toContain('Résidus de pétrole lourd ne peut pas rester en surplus');
    expect(element.querySelector('app-problem-banner.warning')).toBeNull();
  });

  it('annonce la part atteinte par un plan partiel, en avertissement', () => {
    const element: HTMLElement = render({ kind: 'infeasible', detail: PARTIAL_PROBLEM.detail!, infeasible: PARTIAL_PROBLEM }).nativeElement;

    expect(text(element)).toContain('Objectif inatteignable : ce plan produit 63 % du débit demandé.');
    expect(text(element)).toContain('Plafond d’extraction atteint : Pétrole brut');
    expect(element.querySelector('app-problem-banner.warning')).not.toBeNull();
  });

  it('propose de réessayer quand le serveur ne répond pas', () => {
    const fixture = render({ kind: 'unavailable', detail: UNAVAILABLE_DETAIL });
    let retried = false;
    fixture.componentInstance.retry.subscribe(() => (retried = true));

    (fixture.nativeElement.querySelector('button.retry') as HTMLButtonElement).click();

    expect(text(fixture.nativeElement)).toContain('Le serveur ne répond pas.');
    expect(retried).toBe(true);
  });

  it('ne montre que les erreurs de champ qu’aucun champ ne sait afficher', () => {
    const mapped = render({
      kind: 'invalid-request',
      detail: 'Requête invalide.',
      fieldErrors: [{ field: 'targets[0].ratePerMinute', message: 'trop grand' }],
    });
    expect(mapped.nativeElement.querySelector('app-problem-banner')).toBeNull();

    const unmapped = render({
      kind: 'invalid-request',
      detail: 'Requête invalide.',
      fieldErrors: [{ field: 'tier', message: 'doit être entre 0 et 9' }],
    });
    expect(text(unmapped.nativeElement)).toContain('tier : doit être entre 0 et 9');
  });

  it('montre dans le bandeau l’erreur sur les schematics importés, qu’aucun champ ne porte', () => {
    const element: HTMLElement = render({
      kind: 'invalid-request',
      detail: 'Requête invalide.',
      fieldErrors: [{ field: 'schematicIds', message: 'ne peut pas accompagner tier' }],
    }).nativeElement;

    expect(text(element)).toContain('schematicIds : ne peut pas accompagner tier');
  });

  it('explique une production illimitée et propose de passer en débit fixe', () => {
    const fixture = render({ kind: 'unbounded', detail: UNBOUNDED.detail!, unboundedTargets: UNBOUNDED.unboundedTargets! });
    let switched = false;
    fixture.componentInstance.switchToFixed.subscribe(() => (switched = true));
    const element: HTMLElement = fixture.nativeElement;

    expect(text(element.querySelector('.message'))).toBe('Production illimitée');
    expect(text(element)).toContain(UNBOUNDED.detail!);
    expect(text(element)).toContain('Objectifs illimités : Eau');
    (element.querySelector('button.switch-to-fixed') as HTMLButtonElement).click();
    expect(switched).toBe(true);
  });

  it('ne répète pas dans le bandeau les erreurs de plafond, déjà montrées dans Mes ressources', () => {
    const element: HTMLElement = render({
      kind: 'invalid-request',
      detail: 'Requête invalide.',
      fieldErrors: [{ field: 'resourceLimits[3].ratePerMinute', message: 'trop grand' }],
    }).nativeElement;

    expect(element.querySelector('app-problem-banner')).toBeNull();
  });

  it('montre le detail d’une requête invalide sans erreur de champ', () => {
    const element: HTMLElement = render({ kind: 'invalid-request', detail: 'Corps illisible.', fieldErrors: [] }).nativeElement;

    expect(text(element)).toContain('Corps illisible.');
  });
});
