import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../api/api.config';
import type { PlanRequestDto } from '../api/generated';
import {
  ALTERNATES,
  COMPUTER_PLAN,
  ITEMS,
  MAXIMISED_PLAN,
  PARTIAL_PROBLEM,
  RESOURCES,
  UNBOUNDED,
  ZERO_PROBLEM,
} from '../testing/samples';
import { PlannerState } from './planner-state';

const REQUEST: PlanRequestDto = { targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] };
/** REQUEST telle qu'elle part : le mode courant y est toujours. */
const SENT: PlanRequestDto = { ...REQUEST, mode: 'FIXED' };

describe('PlannerState', () => {
  let http: HttpTestingController;
  let state: PlannerState;

  // whenStable() attendrait la fin des requêtes ouvertes : on avance plutôt d'une macrotâche entre deux ticks.
  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const flushCatalog = async () => {
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    await settle();
  };

  const answerPlan = async (body: object, status = 200) => {
    await settle();
    http.expectOne({ method: 'POST', url: '/api/plans' }).flush(body, {
      status,
      statusText: status === 200 ? 'OK' : 'Erreur',
    });
    await settle();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
  });

  afterEach(() => http.verify());

  it('charge le catalogue au démarrage et en expose les comptes', async () => {
    await flushCatalog();

    expect(state.itemsCount()).toBe(ITEMS.length);
    expect(state.alternatesCount()).toBe(ALTERNATES.length);
  });

  it('n’envoie aucun plan avant le premier calcul', async () => {
    await flushCatalog();

    http.expectNone('/api/plans');
    expect(state.displayedPlan()).toBeUndefined();
    expect(state.submitted()).toBeUndefined();
  });

  it('calcule le plan au clic et l’expose avec les items qu’il contient', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    expect(state.submitted()).toEqual(SENT);
    expect(state.displayedRequest()).toEqual(SENT);
    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.scale()).toBe(1);
    expect(state.problem()).toBeUndefined();
    expect([...state.planItemIds()].sort()).toEqual(
      ['Desc_CircuitBoard_C', 'Desc_Computer_C', 'Desc_HeavyOilResidue_C', 'Desc_LiquidOil_C', 'Desc_Plastic_C'],
    );
  });

  it('affiche le plan partiel d’un 422 avec son facteur d’échelle', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(PARTIAL_PROBLEM, 422);

    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.scale()).toBe(0.63);
    expect(state.problem()?.kind).toBe('infeasible');
  });

  it('garde le bandeau du plan partiel tant que le nouveau calcul n’a pas répondu', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(PARTIAL_PROBLEM, 422);

    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 1 }] });
    await settle();

    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.problem()?.kind).toBe('infeasible');
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
    expect(state.problem()).toBeUndefined();
  });

  it('n’affiche aucun plan pour un 422 à λ = 0', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(ZERO_PROBLEM, 422);

    expect(state.displayedPlan()).toBeUndefined();
    expect(state.scale()).toBe(0);
  });

  it('expose les erreurs de champ d’un 400 par chemin JSON', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(
      {
        type: '/problems/invalid-request',
        status: 400,
        detail: 'Requête invalide.',
        errors: [{ field: 'targets[0].ratePerMinute', message: 'doit être supérieur à 1e-6' }],
      },
      400,
    );

    expect(state.fieldErrors()).toEqual({ 'targets[0].ratePerMinute': 'doit être supérieur à 1e-6' });
  });

  it('n’expose plus les erreurs de champ d’un 400 pendant le calcul suivant', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(
      {
        type: '/problems/invalid-request',
        status: 400,
        detail: 'Requête invalide.',
        errors: [{ field: 'resourceLimits[0].ratePerMinute', message: 'plafond refusé' }],
      },
      400,
    );

    state.calculate({ ...REQUEST, resourceLimits: [{ itemId: 'Desc_OreCopper_C', ratePerMinute: 10 }] });
    await settle();

    expect(state.fieldErrors()).toEqual({});
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });

  it('garde le plan précédent pendant un nouveau calcul', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 10 }] });
    await settle();

    expect(state.isCalculating()).toBe(true);
    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.displayedRequest()).toEqual(SENT);
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
    expect(state.isCalculating()).toBe(false);
  });

  it('annule la requête en cours quand on relance le calcul', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await settle();
    const first = http.expectOne('/api/plans');

    state.calculate({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 10 }] });
    await settle();

    expect(first.cancelled).toBe(true);
    http.expectOne('/api/plans').flush(COMPUTER_PLAN);
    await settle();
  });

  it('recalcule la même requête quand on clique à nouveau', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    state.calculate({ ...REQUEST });
    await answerPlan(COMPUTER_PLAN);
  });

  it('efface le plan à la réinitialisation', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    state.reset();
    await settle();

    expect(state.submitted()).toBeUndefined();
    expect(state.displayedPlan()).toBeUndefined();
    expect(state.problem()).toBeUndefined();
  });

  it('relance le calcul après une erreur serveur', async () => {
    await flushCatalog();
    state.calculate(REQUEST);
    await answerPlan({ type: '/problems/internal-error', status: 500 }, 500);
    expect(state.problem()?.kind).toBe('unavailable');

    state.retryPlan();
    await answerPlan(COMPUTER_PLAN);

    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
  });

  it('signale un catalogue indisponible et le relit sur demande', async () => {
    await settle();
    http.expectOne('/api/items').flush(null, { status: 0, statusText: 'Unknown Error' });
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    await settle();
    expect(state.catalogFailed()).toBe(true);

    state.retryCatalog();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    await settle();

    expect(state.catalogFailed()).toBe(false);
    expect(state.itemsCount()).toBe(ITEMS.length);
  });

  describe('mode et plafonds (D-76, D-77)', () => {
    const sentBody = () => http.expectOne({ method: 'POST', url: '/api/plans' }).request.body as PlanRequestDto;

    it('charge les ressources plafonnables avec le catalogue', async () => {
      await flushCatalog();

      expect(state.resources.value()).toEqual(RESOURCES);
    });

    it('envoie le mode courant et seulement les plafonds remplis', async () => {
      await flushCatalog();
      state.mode.set('MAXIMISE');
      state.calculate({
        ...REQUEST,
        resourceLimits: [
          { itemId: 'Desc_OreCopper_C', ratePerMinute: NaN },
          { itemId: 'Desc_LiquidOil_C', ratePerMinute: 0 },
        ],
      });
      await settle();

      expect(sentBody()).toEqual({
        ...REQUEST,
        mode: 'MAXIMISE',
        resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 0 }],
      });
    });

    it('n’envoie pas resourceLimits sans plafond saisi', async () => {
      await flushCatalog();
      state.calculate({ ...REQUEST, resourceLimits: [{ itemId: 'Desc_OreCopper_C', ratePerMinute: NaN }] });
      await settle();

      expect(sentBody()).toEqual(SENT);
    });

    it('change de mode sans calculer tant qu’aucun plan n’a été demandé', async () => {
      await flushCatalog();
      state.setMode('MAXIMISE');
      await settle();

      expect(state.mode()).toBe('MAXIMISE');
      http.expectNone('/api/plans');
    });

    it('relance le calcul avec les mêmes objectifs quand le mode change', async () => {
      await flushCatalog();
      state.calculate({ ...REQUEST, resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 300 }] });
      await answerPlan(COMPUTER_PLAN);

      state.setMode('MAXIMISE');
      await settle();

      expect(sentBody()).toEqual({
        ...REQUEST,
        mode: 'MAXIMISE',
        resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 300 }],
      });
    });

    it('expose λ d’un plan maximisé', async () => {
      await flushCatalog();
      state.mode.set('MAXIMISE');
      state.calculate(REQUEST);
      await answerPlan(MAXIMISED_PLAN);

      expect(state.scale()).toBe(2.6249);
    });

    it('lit un 422 unbounded-plan et repasse en débit fixe avec les mêmes nombres', async () => {
      await flushCatalog();
      state.mode.set('MAXIMISE');
      state.calculate(REQUEST);
      await answerPlan(UNBOUNDED, 422);
      expect(state.problem()?.kind).toBe('unbounded');
      expect(state.displayedPlan()).toBeUndefined();

      state.setMode('FIXED');
      await settle();

      expect(sentBody()).toEqual(SENT);
    });

    it('remet le mode en débit fixe à la réinitialisation', async () => {
      await flushCatalog();
      state.setMode('MAXIMISE');

      state.reset();

      expect(state.mode()).toBe('FIXED');
    });
  });
});
