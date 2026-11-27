import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import { ALTERNATES, COMPUTER_PLAN, ITEMS, PARTIAL_PROBLEM } from '../../testing/samples';
import { PlannerState } from '../planner-state';
import { PlannerPage } from './planner-page';

describe('PlannerPage', () => {
  let http: HttpTestingController;
  let state: PlannerState;
  let element: HTMLElement;

  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const answer = async (body: object, status = 200) => {
    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    await settle();
    http.expectOne('/api/plans').flush(body, { status, statusText: status === 200 ? 'OK' : 'Erreur' });
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    const fixture = TestBed.createComponent(PlannerPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    await settle();
  });

  it('invite à calculer un plan avant le premier calcul', () => {
    expect(element.querySelector('.empty-state')?.textContent).toContain(
      'Choisis un item et un débit, puis calcule le plan.',
    );
    expect(element.querySelector('app-summary-cards')).toBeNull();
  });

  it('affiche cartes, alerte et plan une fois le plan reçu', async () => {
    await answer(COMPUTER_PLAN);

    expect(element.querySelector('.empty-state')).toBeNull();
    expect(element.querySelector('app-summary-cards')).not.toBeNull();
    expect(element.querySelectorAll('app-byproduct-alerts .alert')).toHaveLength(1);
    expect(element.querySelector('app-plan-view h2')?.textContent).toContain('5 Ordinateur(s) /min');
  });

  it('affiche le plan partiel sous son bandeau d’avertissement', async () => {
    await answer(PARTIAL_PROBLEM, 422);

    expect(element.querySelector('app-plan-problem app-problem-banner.warning')).not.toBeNull();
    expect(element.querySelector('app-plan-view')).not.toBeNull();
  });

  it('montre une barre de progression pendant le premier calcul', async () => {
    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    await settle();

    expect(element.querySelector('mat-progress-bar')).not.toBeNull();
    expect(element.querySelector('.empty-state')).toBeNull();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });
});
