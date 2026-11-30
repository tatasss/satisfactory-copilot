import { Service, computed, signal, untracked } from '@angular/core';

import { planResource } from '../api/generated/@angular/common.gen';
import type { PlanRequestDto, PlanResponse } from '../api/generated';
import { type Problem, toProblem } from '../api/problem';
import type { ImportedProgress } from './objective/mam-research/mam-research';

/** Mode du calcul (D-71) : débits fixes à atteindre, ou proportions à maximiser sous les plafonds. */
export type PlanMode = NonNullable<PlanRequestDto['mode']>;

/**
 * Brouillon du panneau Objectif, gardé en mémoire quand la page du planificateur est détruite en changeant d'écran
 * (D-103) : le mode, le formulaire (`Objective`, dont le panneau vérifie la forme) et l'origine de la progression importée.
 */
export interface PlannerDraft {
  mode: PlanMode;
  form: unknown;
  importedFrom?: ImportedProgress;
}

/**
 * État de l'écran du planificateur (D-30) : la dernière requête soumise et le plan qui en découle ; le catalogue est
 * dans `CatalogState` (D-85).
 * Le plan n'est calculé qu'au clic sur Calculer ({@link calculate}), jamais à la frappe.
 */
@Service()
export class PlannerState {
  /**
   * Mode du prochain calcul (D-76) ; il part dans chaque requête. Le panneau Objectif le change et recalcule depuis le
   * formulaire (D-81), jamais depuis la dernière requête soumise.
   */
  readonly mode = signal<PlanMode>('FIXED');

  /**
   * Formulaire laissé par la page quand on quitte l'écran, que la page suivante remet sans recalculer ; en mémoire seulement
   * (un rechargement passe par `sessionStorage`, D-103). Effacé par {@link reset}.
   */
  draft: PlannerDraft | undefined;

  private readonly request = signal<PlanRequestDto | undefined>(undefined);
  /** Dernière requête soumise ; `undefined` avant le premier calcul et après {@link reset}. */
  readonly submitted = this.request.asReadonly();

  private readonly plan = planResource(() => {
    const body = this.request();
    return body ? { body } : undefined;
  });

  readonly isCalculating = computed(() => this.plan.isLoading());

  /**
   * Le chunk de la vue du plan n'a pas pu se charger (D-92) : le bandeau d'erreur de la page est affiché. Posé par ce
   * bandeau (`ViewFailedMark`) tant qu'il existe.
   */
  readonly viewFailed = signal(false);

  /**
   * Texte de la région d'annonce de l'écran (D-68) : le calcul en cours, puis l'arrivée d'un plan complet. Vide sinon :
   * une erreur, un plan partiel ou une vue du plan qui ne se charge pas (D-103) est déjà annoncé par son bandeau
   * (`role="alert"`), et « Plan calculé » serait faux.
   */
  readonly announcement = computed(() => {
    if (this.plan.isLoading()) {
      return 'Calcul du plan…';
    }
    return this.plan.hasValue() && !this.viewFailed() ? 'Plan calculé' : '';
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

  /** Erreur dont {@link dismissFieldErrors} a levé les erreurs de champ ; la réponse suivante en est une autre. */
  private readonly dismissed = signal<Problem | undefined>(undefined);

  /**
   * L'instantané laissé par « Réessayer » avant le rechargement n'a pas pu être relu (D-108) : la page l'annonce par un
   * bandeau, jusqu'au calcul suivant ou à {@link reset}.
   */
  readonly restoreFailed = signal(false);

  /**
   * Erreurs d'un 400 `invalid-request`, par chemin JSON (`targets[0].ratePerMinute`). Vides pendant un calcul : leurs
   * indices (`resourceLimits[i]`) suivent la requête qui les a produites, pas celle en cours.
   */
  readonly fieldErrors = computed<Record<string, string>>(() => {
    if (this.plan.isLoading()) {
      return {};
    }
    const problem = this.problem();
    if (problem?.kind !== 'invalid-request' || problem === this.dismissed()) {
      return {};
    }
    return Object.fromEntries(problem.fieldErrors.map(error => [error.field, error.message]));
  });

  /**
   * Lève les erreurs de champ du serveur jusqu'à la prochaine réponse (D-106) : appelée à chaque soumission, elle laisse
   * renvoyer la même valeur ; si le serveur la refuse encore, l'erreur revient avec sa réponse.
   */
  dismissFieldErrors(): void {
    this.dismissed.set(untracked(this.problem));
  }

  /**
   * Remet les erreurs de champ du serveur que le dernier {@link dismissFieldErrors} a levées (D-108) : la soumission
   * n'est pas partie, une autre erreur l'a bloquée, et rien n'a été renvoyé au serveur. La levée n'agit qu'entre
   * {@link dismissFieldErrors} et la requête suivante : pendant un calcul, {@link fieldErrors} est vide, et la réponse
   * apporte une nouvelle erreur. Il n'y a donc jamais d'autre levée à remettre que « aucune ».
   */
  restoreFieldErrors(): void {
    this.dismissed.set(undefined);
  }

  /** Items consommés ou produits par les étapes du plan affiché, pour proposer les alternatives (D-34). */
  readonly planItemIds = computed(() => {
    const ids = new Set<string>();
    for (const step of this.displayedPlan()?.steps ?? []) {
      [...step.inputs, ...step.outputs].forEach(rate => ids.add(rate.item.id));
    }
    return ids;
  });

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
    this.restoreFailed.set(false);
    this.keepDisplayedPlan();
    this.request.set(body);
  }

  reset(): void {
    this.draft = undefined;
    this.mode.set('FIXED');
    this.restoreFailed.set(false);
    this.kept.set(undefined);
    this.keptRequest.set(undefined);
    this.keptProblem.set(undefined);
    this.request.set(undefined);
  }

  retryPlan(): void {
    this.keepDisplayedPlan();
    this.plan.reload();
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
