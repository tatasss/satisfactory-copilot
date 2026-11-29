import { ComponentFixture, DeferBlockBehavior, DeferBlockState, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import { ALTERNATES, COMPUTER_PLAN, ITEMS, MAM_RESEARCH, MAXIMISED_PLAN, PARTIAL_PROBLEM, RESOURCES, UNBOUNDED } from '../../testing/samples';
import { PlannerState } from '../planner-state';
import { PlannerPage } from './planner-page';

describe('PlannerPage', () => {
  let http: HttpTestingController;
  let state: PlannerState;
  let element: HTMLElement;
  let fixture: ComponentFixture<PlannerPage>;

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

  /**
   * La vue du plan est un bloc @defer (D-92) : son chunk se charge de façon asynchrone, même en Playthrough, et un
   * chargement de plus de 150 ms passe par @loading, tenu 300 ms par un minuteur que `whenStable` n'attend pas.
   */
  const viewShown = () =>
    vi.waitFor(
      () => {
        if (!element.querySelector('app-plan-view h2')) {
          throw new Error('vue du plan pas encore rendue');
        }
      },
      { timeout: 2000 },
    );

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    fixture = TestBed.createComponent(PlannerPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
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
    await viewShown();

    expect(element.querySelector('.empty-state')).toBeNull();
    expect(element.querySelector('app-summary-cards')).not.toBeNull();
    expect(element.querySelectorAll('app-byproduct-alerts .alert')).toHaveLength(1);
    expect(element.querySelector('app-plan-view h2')?.textContent).toContain('5 Ordinateur(s) /min');
  });

  it('affiche le plan partiel sous son bandeau d’avertissement', async () => {
    await answer(PARTIAL_PROBLEM, 422);
    await viewShown();

    expect(element.querySelector('app-plan-problem app-problem-banner.warning')).not.toBeNull();
    expect(element.querySelector('app-plan-view')).not.toBeNull();
  });

  it('titre un plan maximisé avec le débit obtenu, pas la proportion saisie', async () => {
    state.mode.set('MAXIMISE');
    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 2 }] });
    await settle();
    http.expectOne('/api/plans').flush(MAXIMISED_PLAN);
    await settle();
    await viewShown();

    expect(element.querySelector('app-plan-view h2')?.textContent).toContain('5,25 Ordinateur(s) /min');
    expect(element.querySelector('app-summary-cards .card.maximum')).not.toBeNull();
  });

  it('repasse en débit fixe et recalcule le formulaire depuis le bandeau d’une production illimitée', async () => {
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const item = await loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
    await item.enterText('ordi');
    await item.selectOption({ text: 'Ordinateur' });
    await (await loader.getHarness(MatInputHarness.with({ selector: '.rate-input' }))).setValue('5');
    await (await loader.getHarness(MatButtonToggleHarness.with({ text: 'Maximiser' }))).check();
    element.querySelector<HTMLButtonElement>('button.calculate')!.click();
    await settle();
    http.expectOne('/api/plans').flush(UNBOUNDED, { status: 422, statusText: 'Erreur' });
    await settle();
    expect(element.querySelector('app-plan-problem')?.textContent).toContain('Production illimitée');

    element.querySelector<HTMLButtonElement>('button.switch-to-fixed')!.click();
    await settle();

    const request = http.expectOne('/api/plans');
    expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }], mode: 'FIXED' });
    request.flush(COMPUTER_PLAN);
    await settle();
    expect(state.mode()).toBe('FIXED');
    expect(document.activeElement?.closest('mat-button-toggle')?.getAttribute('value')).toBe('FIXED');
  });

  it('donne le focus au débit manquant quand « Passer en débit fixe » ne peut pas calculer', async () => {
    const loader = TestbedHarnessEnvironment.loader(fixture);
    await (await loader.getHarness(MatButtonToggleHarness.with({ text: 'Maximiser' }))).check();
    const item = await loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
    await item.enterText('ordi');
    await item.selectOption({ text: 'Ordinateur' });
    element.querySelector<HTMLButtonElement>('button.calculate')!.click();
    await settle();
    http.expectOne('/api/plans').flush(UNBOUNDED, { status: 422, statusText: 'Erreur' });
    await settle();

    element.querySelector<HTMLButtonElement>('button.switch-to-fixed')!.click();
    await settle();

    http.expectNone('/api/plans');
    expect(state.mode()).toBe('FIXED');
    expect(document.activeElement?.classList).toContain('rate-input');
  });

  it('n’invite pas à saisir un débit en mode Maximiser', async () => {
    state.mode.set('MAXIMISE');
    await settle();

    expect(element.querySelector('.empty-state')?.textContent).toContain('Choisis un item, puis calcule le plan.');
  });

  it('montre une barre de progression pendant le premier calcul', async () => {
    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    await settle();

    expect(element.querySelector('mat-progress-bar')).not.toBeNull();
    expect(element.querySelector('.empty-state')).toBeNull();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });

  describe('annonce du calcul aux lecteurs d’écran (D-68)', () => {
    const status = () => element.querySelector('.plan-status[role="status"]');

    it('garde une région d’annonce vide avant le premier calcul', () => {
      expect(status()).not.toBeNull();
      expect(status()?.classList).toContain('cdk-visually-hidden');
      expect(status()?.textContent?.trim()).toBe('');
    });

    it('annonce le calcul en cours puis le plan calculé', async () => {
      state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
      await settle();
      expect(status()?.textContent?.trim()).toBe('Calcul du plan…');

      http.expectOne('/api/plans').flush(COMPUTER_PLAN);
      await settle();
      expect(status()?.textContent?.trim()).toBe('Plan calculé');
    });

    it('n’annonce rien après une erreur du serveur, déjà dans son bandeau', async () => {
      await answer({}, 500);

      expect(status()?.textContent?.trim()).toBe('');
    });

    it('n’annonce rien après un plan partiel, déjà dans son bandeau', async () => {
      await answer(PARTIAL_PROBLEM, 422);

      expect(status()?.textContent?.trim()).toBe('');
    });

    it('vide l’annonce après une réinitialisation', async () => {
      await answer(COMPUTER_PLAN);
      state.reset();
      await settle();

      expect(status()?.textContent?.trim()).toBe('');
    });
  });
});

describe('PlannerPage, vue du plan chargée à part (D-92)', () => {
  let http: HttpTestingController;
  let state: PlannerState;
  let element: HTMLElement;
  let fixture: ComponentFixture<PlannerPage>;

  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting()],
      deferBlockBehavior: DeferBlockBehavior.Manual,
    });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    fixture = TestBed.createComponent(PlannerPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();
  });

  const answer = async () => {
    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    await settle();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  };

  const showView = async (view: DeferBlockState) => {
    const [block] = await fixture.getDeferBlocks();
    await block.render(view);
    await settle();
  };

  it('pose le bloc de la vue avant le premier plan, pour la précharger, sans rien montrer', async () => {
    // Un @defer placé dans le @if (plan) n'existerait qu'au premier plan : son préchargement ne partirait qu'alors.
    expect(await fixture.getDeferBlocks()).toHaveLength(1);
    expect(element.querySelector('app-plan-view')).toBeNull();
    expect(element.querySelector('.view-loading')).toBeNull();
    expect(element.querySelector('.empty-state')).not.toBeNull();
  });

  it('montre les cartes tout de suite et une barre de progression pendant le chargement de la vue', async () => {
    await answer();
    await showView(DeferBlockState.Loading);

    expect(element.querySelector('app-summary-cards')).not.toBeNull();
    expect(element.querySelector('app-plan-view')).toBeNull();
    expect(element.querySelector('.view-loading mat-progress-bar')?.getAttribute('aria-label')).toBe(
      'Chargement de la vue du plan',
    );
    expect(element.querySelector('.view-loading')?.textContent).toContain('Chargement de la vue du plan…');
  });

  it('montre la vue du plan une fois chargée', async () => {
    await answer();
    await showView(DeferBlockState.Complete);

    expect(element.querySelector('app-plan-view h2')?.textContent).toContain('5 Ordinateur(s) /min');
  });

  it('signale une vue qui ne se charge pas et propose de recharger la page', async () => {
    await answer();
    await showView(DeferBlockState.Error);
    const page = fixture.componentInstance as unknown as { reloadPage: () => void };
    const reload = vi.spyOn(page, 'reloadPage').mockImplementation(() => undefined);

    const banner = element.querySelector('app-problem-banner.view-error');
    expect(banner?.getAttribute('role')).toBe('alert');
    expect(banner?.textContent).toContain('La vue du plan n’a pas pu se charger. Recharge la page pour réessayer : le formulaire sera remis à zéro.');
    banner?.querySelector<HTMLButtonElement>('button.retry')?.click();

    expect(reload).toHaveBeenCalledOnce();
  });

  it('retire la vue du plan après une réinitialisation, puis la remontre au plan suivant', async () => {
    await answer();
    await showView(DeferBlockState.Complete);

    state.reset();
    await settle();
    expect(element.querySelector('app-plan-view')).toBeNull();
    expect(element.querySelector('.empty-state')).not.toBeNull();

    await answer();
    expect(element.querySelector('app-plan-view')).not.toBeNull();
  });
});
