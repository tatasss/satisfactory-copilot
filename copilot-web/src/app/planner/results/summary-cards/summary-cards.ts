import { Component, computed, input } from '@angular/core';

import type { BottleneckDto, PlanResponse } from '../../../api/generated';
import { FrNumberPipe, PowerPipe, RatePipe, ScalePipe } from '../../../shared/format/format.pipes';

/** Libellé d'un goulot d'un plan maximisé (D-78). */
const BOTTLENECK_LABELS: Record<BottleneckDto['kind'], string> = {
  CAP: 'plafond atteint',
  FORBIDDEN_SURPLUS: 'surplus interdit',
};

/**
 * Les 4 cartes d'indicateurs du plan (D-35) : machines, puissance, ressources brutes, sous-produits ; en tête, pour un
 * plan maximisé, λ et les goulots qui le limitent (D-78).
 */
@Component({
  selector: 'app-summary-cards',
  imports: [FrNumberPipe, PowerPipe, RatePipe, ScalePipe],
  templateUrl: './summary-cards.html',
  styleUrl: './summary-cards.scss',
})
export class SummaryCards {
  readonly plan = input.required<PlanResponse>();

  protected readonly maximised = computed(() => this.plan().mode === 'MAXIMISE');

  protected readonly bottlenecks = computed(() =>
    this.plan().bottlenecks.map(bottleneck => ({
      id: `${bottleneck.kind}:${bottleneck.item.id}`,
      name: bottleneck.item.name,
      label: BOTTLENECK_LABELS[bottleneck.kind],
    })),
  );
}
