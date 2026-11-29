import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../api/api.config';
import type { PlanRequestDto } from '../api/generated';
import {
  COMPUTER_PLAN,
  PARTIAL_PROBLEM,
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

  it('ne lit pas le catalogue, qui appartient à CatalogState (D-85)', async () => {
    await settle();

    http.expectNone('/api/items');
    http.expectNone('/api/alternate-recipes');
    http.expectNone('/api/resources');
    http.expectNone('/api/mam-research');
  });

  it('n’envoie aucun plan avant le premier calcul', async () => {
    await settle();

    http.expectNone('/api/plans');
    expect(state.displayedPlan()).toBeUndefined();
    expect(state.submitted()).toBeUndefined();
  });

  it('calcule le plan au clic et l’expose avec les items qu’il contient', async () => {
    await settle();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    expect(state.submitted()).toEqual(SENT);
    expect(state.displayedRequest()).toEqual(SENT);
    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.problem()).toBeUndefined();
    expect([...state.planItemIds()].sort()).toEqual(
      ['Desc_CircuitBoard_C', 'Desc_Computer_C', 'Desc_HeavyOilResidue_C', 'Desc_LiquidOil_C', 'Desc_Plastic_C'],
    );
  });

  it('affiche le plan partiel d’un 422', async () => {
    await settle();
    state.calculate(REQUEST);
    await answerPlan(PARTIAL_PROBLEM, 422);

    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    expect(state.problem()?.kind).toBe('infeasible');
  });

  it('garde le bandeau du plan partiel tant que le nouveau calcul n’a pas répondu', async () => {
    await settle();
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
    await settle();
    state.calculate(REQUEST);
    await answerPlan(ZERO_PROBLEM, 422);

    expect(state.displayedPlan()).toBeUndefined();
  });

  it('expose les erreurs de champ d’un 400 par chemin JSON', async () => {
    await settle();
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
    await settle();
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

  describe('erreurs de champ levées au renvoi (D-106)', () => {
    const REFUSAL = {
      type: '/problems/invalid-request',
      status: 400,
      detail: 'Requête invalide.',
      errors: [{ field: 'targets[0].ratePerMinute', message: 'débit trop élevé pour ce palier' }],
    };

    it('vide les erreurs de champ jusqu’à la réponse suivante', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(REFUSAL, 400);
      expect(state.fieldErrors()).toEqual({ 'targets[0].ratePerMinute': 'débit trop élevé pour ce palier' });

      state.dismissFieldErrors();

      expect(state.fieldErrors()).toEqual({});
      expect(state.problem()?.kind).toBe('invalid-request');
    });

    it('rend l’erreur quand le serveur refuse encore la même valeur', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(REFUSAL, 400);
      state.dismissFieldErrors();

      state.calculate(REQUEST);
      await answerPlan(REFUSAL, 400);

      expect(state.fieldErrors()).toEqual({ 'targets[0].ratePerMinute': 'débit trop élevé pour ce palier' });
    });

    it('ne change rien quand aucune erreur de champ n’est affichée', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(COMPUTER_PLAN);

      state.dismissFieldErrors();

      expect(state.fieldErrors()).toEqual({});
      expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
    });
  });

  describe('annonce quand la vue du plan ne se charge pas (D-68, D-103)', () => {
    it('annonce le plan calculé tant que la vue n’a pas échoué', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(COMPUTER_PLAN);

      expect(state.announcement()).toBe('Plan calculé');
    });

    it('n’annonce rien quand la vue a échoué, le bandeau d’erreur parlant déjà', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(COMPUTER_PLAN);

      state.viewFailed.set(true);

      expect(state.announcement()).toBe('');
    });

    it('annonce quand même un nouveau calcul en cours', async () => {
      await settle();
      state.calculate(REQUEST);
      await answerPlan(COMPUTER_PLAN);
      state.viewFailed.set(true);

      state.calculate(REQUEST);
      await settle();

      expect(state.announcement()).toBe('Calcul du plan…');
      http.expectOne('/api/plans').flush(COMPUTER_PLAN);
      await settle();
    });
  });

  it('garde le plan précédent pendant un nouveau calcul', async () => {
    await settle();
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
    await settle();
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
    await settle();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    state.calculate({ ...REQUEST });
    await answerPlan(COMPUTER_PLAN);
  });

  it('efface le plan à la réinitialisation', async () => {
    await settle();
    state.calculate(REQUEST);
    await answerPlan(COMPUTER_PLAN);

    state.reset();
    await settle();

    expect(state.submitted()).toBeUndefined();
    expect(state.displayedPlan()).toBeUndefined();
    expect(state.problem()).toBeUndefined();
  });

  it('relance le calcul après une erreur serveur', async () => {
    await settle();
    state.calculate(REQUEST);
    await answerPlan({ type: '/problems/internal-error', status: 500 }, 500);
    expect(state.problem()?.kind).toBe('unavailable');

    state.retryPlan();
    await answerPlan(COMPUTER_PLAN);

    expect(state.displayedPlan()).toEqual(COMPUTER_PLAN);
  });

  describe('mode et plafonds (D-76, D-77)', () => {
    const sentBody = () => http.expectOne({ method: 'POST', url: '/api/plans' }).request.body as PlanRequestDto;

    it('envoie le mode courant et seulement les plafonds remplis', async () => {
      await settle();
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
      await settle();
      state.calculate({ ...REQUEST, resourceLimits: [{ itemId: 'Desc_OreCopper_C', ratePerMinute: NaN }] });
      await settle();

      expect(sentBody()).toEqual(SENT);
    });

    it('lit un 422 unbounded-plan comme un problème sans plan', async () => {
      await settle();
      state.mode.set('MAXIMISE');
      state.calculate(REQUEST);
      await answerPlan(UNBOUNDED, 422);

      expect(state.problem()?.kind).toBe('unbounded');
      expect(state.displayedPlan()).toBeUndefined();
    });

    it('remet le mode en débit fixe à la réinitialisation', async () => {
      await settle();
      state.mode.set('MAXIMISE');

      state.reset();

      expect(state.mode()).toBe('FIXED');
    });
  });
});
