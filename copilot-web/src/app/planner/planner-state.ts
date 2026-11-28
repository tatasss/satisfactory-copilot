import { Service, computed, signal, untracked } from '@angular/core';

import {
  alternateRecipesResource,
  itemsResource,
  planResource,
  resourcesResource,
} from '../api/generated/@angular/common.gen';
import type { PlanRequestDto, PlanResponse } from '../api/generated';
import { type Problem, toProblem } from '../api/problem';

/** Mode du calcul (D-71) : débits fixes à atteindre, ou proportions à maximiser sous les plafonds. */
export type PlanMode = NonNullable<PlanRequestDto['mode']>;

/**
 * État de l'écran du planificateur (D-30) : le catalogue, la dernière requête soumise et le plan qui en découle.
 * Le plan n'est calculé qu'au clic sur Calculer ({@link calculate}), jamais à la frappe.
 */
@Service()
export class PlannerState {
  /** Tous les items, pour l'autocomplétion de l'objectif (D-23). */
  readonly items = itemsResource(() => ({}));
  /** Toutes les recettes alternatives, pour les chips (D-34). */
  readonly alternateRecipes = alternateRecipesResource(() => ({}));
  /** Sources plafonnables et leur maximum sur la carte, pour la section « Mes ressources » (D-77). */
  readonly resources = resourcesResource(() => ({}));

  /** Mode du prochain calcul (D-76) ; il part dans chaque requête. */
  readonly mode = signal<PlanMode>('FIXED');

  private readonly request = signal<PlanRequestDto | undefined>(undefined);
  /** Dernière requête soumise ; `undefined` avant le premier calcul et après {@link reset}. */
  readonly submitted = this.request.asReadonly();

  private readonly plan = planResource(() => {
    const body = this.request();
    return body ? { body } : undefined;
  });

  readonly isCalculating = computed(() => this.plan.isLoading());

  /**
   * Texte de la région d'annonce de l'écran (D-68) : le calcul en cours, puis l'arrivée d'un plan complet. Vide sinon :
   * une erreur ou un plan partiel est déjà annoncé par son bandeau (`role="alert"`).
   */
  readonly announcement = computed(() => {
    if (this.plan.isLoading()) {
      return 'Calcul du plan…';
    }
    return this.plan.hasValue() ? 'Plan calculé' : '';
  });

  /** Plan à l'écran au moment où un calcul démarre : il reste affiché tant que la réponse n'est pas arrivée. */
  private readonly kept = signal<PlanResponse | undefined>(undefined);
  /** Requête du plan gardé, pour que le titre corresponde au plan affiché pendant un calcul. */
  private readonly keptRequest = signal<PlanRequestDto | undefined>(undefined);
  /** Erreur du plan gardé : le bandeau d'un plan partiel reste au-dessus de lui pendant un calcul. */
  private readonly keptProblem = signal<Problem | undefined>(undefined);

  /** Erreur du plan affiché : celle de la dernière réponse, gardée pendant un calcul avec le plan qu'elle accompagne. */
  readonly problem = computed<Problem | undefined>(() => {
    if (this.plan.status() === 'error') {
      return toProblem(this.plan.error());
    }
    return this.plan.isLoading() ? this.keptProblem() : undefined;
  });

  /**
   * Plan à afficher : la réponse 200, ou le plan partiel d'un 422 (D-36). Pendant un calcul, le plan précédent
   * reste affiché ; il disparaît après une réinitialisation ou une erreur sans plan.
   */
  readonly displayedPlan = computed(() => (this.plan.isLoading() ? this.kept() : this.currentPlan()));

  /** Requête qui a produit le plan affiché (D-35) : la précédente tant que le nouveau calcul n'a pas répondu. */
  readonly displayedRequest = computed(() => (this.plan.isLoading() ? this.keptRequest() : this.request()));

  /** λ : part de l'objectif atteinte par un 422, ou multiple des proportions d'un plan maximisé ; 1 sinon. */
  readonly scale = computed(() => {
    const problem = this.problem();
    if (problem?.kind === 'infeasible') {
      return problem.infeasible.scale ?? 0;
    }
    return this.displayedPlan()?.scale ?? 1;
  });

  /**
   * Erreurs d'un 400 `invalid-request`, par chemin JSON (`targets[0].ratePerMinute`). Vides pendant un calcul : leurs
   * indices (`resourceLimits[i]`) suivent la requête qui les a produites, pas celle en cours.
   */
  readonly fieldErrors = computed<Record<string, string>>(() => {
    if (this.plan.isLoading()) {
      return {};
    }
    const problem = this.problem();
    if (problem?.kind !== 'invalid-request') {
      return {};
    }
    return Object.fromEntries(problem.fieldErrors.map(error => [error.field, error.message]));
  });

  /** Items consommés ou produits par les étapes du plan affiché, pour proposer les alternatives (D-34). */
  readonly planItemIds = computed(() => {
    const ids = new Set<string>();
    for (const step of this.displayedPlan()?.steps ?? []) {
      [...step.inputs, ...step.outputs].forEach(rate => ids.add(rate.item.id));
    }
    return ids;
  });

  readonly itemsCount = computed(() => (this.items.hasValue() ? this.items.value().length : undefined));
  readonly alternatesCount = computed(() =>
    this.alternateRecipes.hasValue() ? this.alternateRecipes.value().length : undefined,
  );
  readonly catalogLoading = computed(
    () => this.items.isLoading() || this.alternateRecipes.isLoading() || this.resources.isLoading(),
  );
  readonly catalogFailed = computed(
    () =>
      this.items.status() === 'error' ||
      this.alternateRecipes.status() === 'error' ||
      this.resources.status() === 'error',
  );

  /**
   * Soumet une requête dans le mode courant ; un nouvel appel annule la requête en cours, même identique. Seuls les
   * plafonds remplis partent (un débit NaN est un champ vide), et `resourceLimits` est omis quand il n'en reste aucun.
   */
  calculate(request: PlanRequestDto): void {
    const { resourceLimits, ...rest } = request;
    const body: PlanRequestDto = { ...rest, mode: untracked(this.mode) };
    const filled = (resourceLimits ?? []).filter(limit => Number.isFinite(limit.ratePerMinute));
    if (filled.length > 0) {
      body.resourceLimits = filled;
    }
    this.keepDisplayedPlan();
    this.request.set(body);
  }

  /** Change de mode ; si un plan a déjà été demandé, le recalcule avec les mêmes nombres dans le nouveau mode. */
  setMode(mode: PlanMode): void {
    this.mode.set(mode);
    const submitted = untracked(this.request);
    if (submitted) {
      this.calculate(submitted);
    }
  }

  reset(): void {
    this.mode.set('FIXED');
    this.kept.set(undefined);
    this.keptRequest.set(undefined);
    this.keptProblem.set(undefined);
    this.request.set(undefined);
  }

  retryPlan(): void {
    this.keepDisplayedPlan();
    this.plan.reload();
  }

  /** Relit seulement les lectures du catalogue en erreur. */
  retryCatalog(): void {
    if (this.items.status() === 'error') {
      this.items.reload();
    }
    if (this.alternateRecipes.status() === 'error') {
      this.alternateRecipes.reload();
    }
    if (this.resources.status() === 'error') {
      this.resources.reload();
    }
  }

  private keepDisplayedPlan(): void {
    this.kept.set(untracked(() => this.displayedPlan()));
    this.keptRequest.set(untracked(() => this.displayedRequest()));
    this.keptProblem.set(untracked(() => this.problem()));
  }

  private currentPlan(): PlanResponse | undefined {
    if (this.plan.hasValue()) {
      return this.plan.value();
    }
    const problem = this.problem();
    return problem?.kind === 'infeasible' ? (problem.infeasible.partialPlan ?? undefined) : undefined;
  }
}
