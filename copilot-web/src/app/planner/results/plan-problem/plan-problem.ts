import { Component, computed, input, output } from '@angular/core';

import type { BottleneckDto, FieldErrorDto } from '../../../api/generated';
import type { Problem } from '../../../api/problem';
import { formatPercent } from '../../../shared/format/format';
import { ProblemBanner } from '../../../shared/problem-banner/problem-banner';
import { ALTERNATES_FIELD_PREFIX, ITEM_FIELD, RATE_FIELD } from '../../field-paths';

/** Bandeau du dernier calcul en erreur (D-36), selon le type de ProblemDetail. */
@Component({
  selector: 'app-plan-problem',
  imports: [ProblemBanner],
  templateUrl: './plan-problem.html',
  styleUrl: './plan-problem.scss',
})
export class PlanProblem {
  readonly problem = input.required<Problem>();
  readonly retry = output<void>();

  /** Erreurs de champ qu'aucun champ du panneau Objectif ne sait afficher. */
  protected readonly unmappedFieldErrors = computed<FieldErrorDto[]>(() => {
    const problem = this.problem();
    if (problem.kind !== 'invalid-request') {
      return [];
    }
    return problem.fieldErrors.filter(
      error =>
        error.field !== ITEM_FIELD && error.field !== RATE_FIELD && !error.field.startsWith(ALTERNATES_FIELD_PREFIX),
    );
  });

  /** Message principal d'un 422 : la part atteinte si un plan partiel existe, sinon le detail du serveur. */
  protected readonly partialMessage = computed(() => {
    const problem = this.problem();
    if (problem.kind !== 'infeasible' || !problem.infeasible.partialPlan) {
      return undefined;
    }
    const percent = formatPercent((problem.infeasible.scale ?? 0) * 100);
    return `Objectif inatteignable : ce plan produit ${percent} du débit demandé.`;
  });

  protected bottleneckText(bottleneck: BottleneckDto): string {
    switch (bottleneck.kind) {
      case 'CAP':
        return `Plafond d’extraction atteint : ${bottleneck.item.name}`;
      case 'FORBIDDEN_SURPLUS':
        return `${bottleneck.item.name} ne peut pas rester en surplus`;
      default:
        return bottleneck.item.name;
    }
  }

  protected names(items: { name: string }[] | undefined): string {
    return (items ?? []).map(item => item.name).join(', ');
  }
}
