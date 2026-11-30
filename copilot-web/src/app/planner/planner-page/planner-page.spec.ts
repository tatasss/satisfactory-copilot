import { ComponentFixture, DeferBlockBehavior, DeferBlockState, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import { CatalogState } from '../../shared/catalog/catalog-state';
import { SaveState } from '../../shared/savegame/save-state';
import { ALTERNATES, COMPUTER_PLAN, ITEMS, MAM_RESEARCH, MAXIMISED_PLAN, PARTIAL_PROBLEM, RESOURCES, UNBOUNDED } from '../../testing/samples';
import { type FakeSaveState, PROGRESS, fakeSaveState, reportWith } from '../fake-save-state';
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
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: fakeSaveState() }] });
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

  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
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
      providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: fakeSaveState() }],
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

  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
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

  /** Remplit le formulaire par ses champs, calcule, puis fait échouer le chargement de la vue du plan. */
  const calculateThenFailView = async () => {
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const item = await loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
    await item.enterText('ordi');
    await item.selectOption({ text: 'Ordinateur' });
    await (await loader.getHarness(MatInputHarness.with({ selector: '.rate-input' }))).setValue('5');
    element.querySelector<HTMLButtonElement>('button.calculate')!.click();
    await settle();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
    await showView(DeferBlockState.Error);
  };
  const retry = () => element.querySelector<HTMLButtonElement>('app-problem-banner.view-error button.retry')!.click();
  const mockReload = () =>
    vi
      .spyOn(fixture.componentInstance as unknown as { reloadWindow: () => void }, 'reloadWindow')
      .mockImplementation(() => undefined);

  it('signale une vue qui ne se charge pas et propose de recharger la page en gardant le formulaire', async () => {
    await answer();
    await showView(DeferBlockState.Error);
    const reload = mockReload();

    const banner = element.querySelector('app-problem-banner.view-error');
    expect(banner?.getAttribute('role')).toBe('alert');
    expect(banner?.textContent).toContain(
      'La vue du plan n’a pas pu se charger. Réessayer recharge la page en gardant ton formulaire.',
    );
    retry();

    expect(reload).toHaveBeenCalledOnce();
  });

  it('n’annonce plus « Plan calculé » quand la vue du plan ne se charge pas (D-68)', async () => {
    const status = () => element.querySelector('.plan-status')?.textContent?.trim();
    await answer();
    expect(status()).toBe('Plan calculé');

    await showView(DeferBlockState.Error);

    expect(state.viewFailed()).toBe(true);
    expect(status()).toBe('');
  });

  it('lève l’état d’échec de la vue quand le bandeau disparaît avec le plan', async () => {
    await answer();
    await showView(DeferBlockState.Error);

    state.reset();
    await settle();

    expect(state.viewFailed()).toBe(false);
  });

  it('écrit le formulaire et le mode dans sessionStorage avant de recharger la page (D-103)', async () => {
    await calculateThenFailView();
    let savedBeforeReload: string | null = null;
    const reload = mockReload().mockImplementation(() => {
      savedBeforeReload = sessionStorage.getItem('copilot.pending-plan');
    });

    retry();

    expect(reload).toHaveBeenCalledOnce();
    expect(JSON.parse(savedBeforeReload!)).toEqual({
      mode: 'FIXED',
      form: {
        item: 'Desc_Computer_C',
        rate: 5,
        alternatesEnabled: false,
        alternateIds: [],
        limits: [
          { itemId: 'Desc_OreCopper_C', rate: null },
          { itemId: 'Desc_LiquidOil_C', rate: null },
        ],
        mamResearchIds: [],
        schematicIds: null,
      },
    });
  });

  it('recharge quand même la page si le stockage refuse l’écriture', async () => {
    await calculateThenFailView();
    const reload = mockReload();
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('quota dépassé', 'QuotaExceededError');
    });

    retry();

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

describe('PlannerPage, formulaire restauré après un rechargement (D-103)', () => {
  const KEY = 'copilot.pending-plan';
  let http: HttpTestingController;
  let state: PlannerState;
  let element: HTMLElement;
  let fixture: ComponentFixture<PlannerPage>;

  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const create = () => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: fakeSaveState() }] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    fixture = TestBed.createComponent(PlannerPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
  };

  const loadCatalog = async () => {
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();
  };

  /** Démarre la page avec ce qu'un rechargement précédent a laissé dans sessionStorage, puis charge le catalogue. */
  const start = async (stored?: unknown) => {
    if (stored !== undefined) {
      sessionStorage.setItem(KEY, typeof stored === 'string' ? stored : JSON.stringify(stored));
    }
    create();
    await loadCatalog();
  };

  const FORM = {
    item: 'Desc_Computer_C',
    rate: 5,
    alternatesEnabled: true,
    alternateIds: ['Recipe_Alternate_Computer_1_C'],
    limits: [
      { itemId: 'Desc_OreCopper_C', rate: null },
      { itemId: 'Desc_LiquidOil_C', rate: 300 },
    ],
    mamResearchIds: ['Research_Mycelia_2_C'],
  };
  const FIXED_BODY = {
    targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }],
    mode: 'FIXED',
    resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 300 }],
    alternateRecipeIds: ['Recipe_Alternate_Computer_1_C'],
    mamResearchIds: ['Research_Mycelia_2_C'],
  };

  const RESTORE_FAILED = 'Ton formulaire n’a pas pu être repris après le rechargement : saisis-le à nouveau.';
  const restoreBanner = () => element.querySelector('.restore-failed');

  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  it('remplit le formulaire, recalcule le plan et efface la clé', async () => {
    await start({ mode: 'FIXED', form: FORM });

    const request = http.expectOne('/api/plans');
    expect(request.request.body).toEqual(FIXED_BODY);
    request.flush(COMPUTER_PLAN);
    await settle();
    expect(sessionStorage.getItem(KEY)).toBeNull();
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('Ordinateur');
    expect(element.querySelector<HTMLInputElement>('.rate-input')?.value).toBe('5');
    expect(element.querySelector('app-summary-cards')).not.toBeNull();
  });

  it('retrouve le mode Maximiser et recalcule sans débit', async () => {
    await start({
      mode: 'MAXIMISE',
      form: { ...FORM, rate: null, alternatesEnabled: false, alternateIds: [], mamResearchIds: [] },
    });

    const request = http.expectOne('/api/plans');
    expect(request.request.body).toEqual({
      targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 1 }],
      mode: 'MAXIMISE',
      resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 300 }],
    });
    expect(state.mode()).toBe('MAXIMISE');
    request.flush(COMPUTER_PLAN);
    await settle();
  });

  it('efface la clé dès le démarrage, avant que le catalogue soit chargé', async () => {
    sessionStorage.setItem(KEY, JSON.stringify({ mode: 'FIXED', form: FORM }));
    create();
    await settle();

    expect(sessionStorage.getItem(KEY)).toBeNull();
    http.expectNone('/api/plans');
    await loadCatalog();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });

  it('ignore les plafonds, alternatives et recherches qui ne sont plus au catalogue', async () => {
    await start({
      mode: 'FIXED',
      form: {
        ...FORM,
        alternateIds: ['Recipe_Alternate_Computer_1_C', 'Recipe_Disparue_C'],
        limits: [
          { itemId: 'Desc_Disparu_C', rate: 10 },
          { itemId: 'Desc_LiquidOil_C', rate: 300 },
        ],
        mamResearchIds: ['Research_Disparue_C', 'Research_Mycelia_2_C'],
      },
    });

    const request = http.expectOne('/api/plans');
    expect(request.request.body).toEqual(FIXED_BODY);
    request.flush(COMPUTER_PLAN);
    await settle();
  });

  it('montre l’erreur du champ sans calculer quand l’item sauvegardé n’existe plus', async () => {
    await start({ mode: 'FIXED', form: { ...FORM, item: 'Desc_Disparu_C' } });

    http.expectNone('/api/plans');
    expect(element.textContent).toContain('Choisis un item de la liste.');
  });

  it('ignore un JSON illisible', async () => {
    await start('{pas du json');

    http.expectNone('/api/plans');
    expect(sessionStorage.getItem(KEY)).toBeNull();
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('');
    expect(restoreBanner()?.textContent).toContain(RESTORE_FAILED);
    expect(restoreBanner()?.getAttribute('role')).toBe('alert');
  });

  it.each([
    ['un mode inconnu', { mode: 'AUTRE', form: FORM }],
    ['un formulaire absent', { mode: 'FIXED' }],
    ['un formulaire qui n’est pas un objet', { mode: 'FIXED', form: 'texte' }],
    ['un item qui n’est pas du texte', { mode: 'FIXED', form: { ...FORM, item: 42 } }],
    ['des alternatives qui ne sont pas une liste', { mode: 'FIXED', form: { ...FORM, alternateIds: 'x' } }],
    ['une valeur nulle', 'null'],
  ])('ignore une sauvegarde mal formée : %s', async (_nom, stored) => {
    await start(stored);

    http.expectNone('/api/plans');
    expect(sessionStorage.getItem(KEY)).toBeNull();
    expect(state.mode()).toBe('FIXED');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('');
    expect(restoreBanner()?.textContent).toContain(RESTORE_FAILED);
    expect(element.querySelector('.empty-state')).not.toBeNull();
  });

  it('retire l’avertissement d’un instantané illisible au calcul suivant (D-108)', async () => {
    await start('{pas du json');

    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    await settle();

    expect(restoreBanner()).toBeNull();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });

  it('retire l’avertissement d’un instantané illisible à Réinitialiser (D-108)', async () => {
    await start('{pas du json');

    [...element.querySelectorAll<HTMLButtonElement>('button')].find(button => button.textContent?.includes('Réinitialiser'))!.click();
    await settle();

    expect(restoreBanner()).toBeNull();
  });

  it('démarre normalement quand le stockage lève une exception à la lecture', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('accès refusé', 'SecurityError');
    });

    await start();

    http.expectNone('/api/plans');
    expect(element.querySelector('.empty-state')).not.toBeNull();
    expect(restoreBanner()).toBeNull();
  });

  it('ne restaure rien quand la clé ne peut pas être effacée, pour ne pas la rejouer à chaque démarrage', async () => {
    sessionStorage.setItem(KEY, JSON.stringify({ mode: 'FIXED', form: FORM }));
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new DOMException('accès refusé', 'SecurityError');
    });

    create();
    await loadCatalog();

    http.expectNone('/api/plans');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('');
    expect(restoreBanner()).toBeNull();
  });

  it('garde ce que l’utilisateur a saisi pendant le chargement du catalogue', async () => {
    sessionStorage.setItem(KEY, JSON.stringify({ mode: 'FIXED', form: FORM }));
    create();
    await settle();
    const input = element.querySelector<HTMLInputElement>('.item-input');
    expect(input).not.toBeNull();
    input!.value = 'Plas';
    input!.dispatchEvent(new Event('input'));
    await settle();

    await loadCatalog();

    http.expectNone('/api/plans');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('Plas');
    expect(restoreBanner()).toBeNull();
  });

  it('garde le mode choisi pendant le chargement du catalogue (D-108)', async () => {
    sessionStorage.setItem(KEY, JSON.stringify({ mode: 'FIXED', form: FORM }));
    create();
    await settle();
    element.querySelector<HTMLButtonElement>('.mode-toggle mat-button-toggle[value="MAXIMISE"] button')!.click();
    await settle();

    await loadCatalog();

    http.expectNone('/api/plans');
    expect(state.mode()).toBe('MAXIMISE');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('');
    expect(restoreBanner()).toBeNull();
  });

  it('attend que tout le catalogue soit lu avant de restaurer, sans perdre les recherches cochées (revue Opus)', async () => {
    sessionStorage.setItem(KEY, JSON.stringify({ mode: 'FIXED', form: FORM }));
    create();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush({}, { status: 500, statusText: 'Erreur' });
    await settle();

    http.expectNone('/api/plans');

    TestBed.inject(CatalogState).retryCatalog();
    await settle();
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();

    const request = http.expectOne('/api/plans');
    expect(request.request.body).toEqual(FIXED_BODY);
    request.flush(COMPUTER_PLAN);
    await settle();
  });

  it('ne recalcule rien sans clé', async () => {
    await start();

    http.expectNone('/api/plans');
    expect(restoreBanner()).toBeNull();
  });
});

describe('PlannerPage, formulaire gardé en mémoire d’un écran à l’autre', () => {
  let http: HttpTestingController;
  let state: PlannerState;
  let save: FakeSaveState;
  let element: HTMLElement;
  let fixture: ComponentFixture<PlannerPage>;

  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const open = () => {
    fixture = TestBed.createComponent(PlannerPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
  };

  /** Quitte l'écran puis y revient : la page est détruite, `PlannerState` et le catalogue (services racine) restent. */
  const leaveAndReturn = async () => {
    fixture.destroy();
    open();
    await settle();
  };

  const fillForm = async () => {
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const item = await loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
    await item.enterText('ordi');
    await item.selectOption({ text: 'Ordinateur' });
    await (await loader.getHarness(MatInputHarness.with({ selector: '.rate-input' }))).setValue('5');
  };

  const calculate = async () => {
    element.querySelector<HTMLButtonElement>('button.calculate')!.click();
    await settle();
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  };

  beforeEach(async () => {
    save = fakeSaveState();
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: save }] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    open();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  it('retrouve le formulaire et le plan en revenant, sans nouvelle requête', async () => {
    await fillForm();
    await calculate();

    await leaveAndReturn();

    http.expectNone('/api/plans');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('Ordinateur');
    expect(element.querySelector<HTMLInputElement>('.rate-input')?.value).toBe('5');
    expect(element.querySelector('app-summary-cards')).not.toBeNull();
  });

  it('retrouve un formulaire saisi mais jamais calculé, et le mode Maximiser', async () => {
    await fillForm();
    element.querySelector<HTMLButtonElement>('.mode-toggle mat-button-toggle[value="MAXIMISE"] button')!.click();
    await settle();
    http.expectNone('/api/plans');

    await leaveAndReturn();

    http.expectNone('/api/plans');
    expect(state.mode()).toBe('MAXIMISE');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('Ordinateur');
  });

  it('retrouve la progression importée avec son résumé complet', async () => {
    save.fileName.set('partie.sav');
    save.phase.set('ready');
    save.report.set(reportWith(PROGRESS));
    await fillForm();
    element.querySelector<HTMLButtonElement>('.import-button')!.click();
    await settle();
    await calculate();

    await leaveAndReturn();

    http.expectNone('/api/plans');
    expect(element.querySelector('.summary-text')?.textContent?.trim()).toBe(
      'Progression de « partie.sav » : palier 5 (2 jalons sur 4), 58 recherches du MAM',
    );
  });

  it('repart d’un formulaire vide après Réinitialiser, puis un retour', async () => {
    await fillForm();
    await calculate();
    [...element.querySelectorAll<HTMLButtonElement>('button')].find(button => button.textContent?.includes('Réinitialiser'))!.click();
    await settle();

    await leaveAndReturn();

    http.expectNone('/api/plans');
    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('');
    expect(element.querySelector('.empty-state')).not.toBeNull();
  });

  it('laisse « Réessayer » prioritaire sur le brouillon', async () => {
    await fillForm();
    await calculate();
    fixture.destroy();
    sessionStorage.setItem(
      'copilot.pending-plan',
      JSON.stringify({
        mode: 'FIXED',
        form: { item: 'Desc_OreCopper_C', rate: 7, alternatesEnabled: false, alternateIds: [], limits: [], mamResearchIds: [] },
      }),
    );

    open();
    await settle();

    expect(element.querySelector<HTMLInputElement>('.item-input')?.value).toBe('Minerai de cuivre');
    expect(element.querySelector<HTMLInputElement>('.rate-input')?.value).toBe('7');
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });
});
