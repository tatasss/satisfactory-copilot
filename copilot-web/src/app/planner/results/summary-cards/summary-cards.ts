import { Component, computed, input } from '@angular/core';

import type { BottleneckDto, PlanResponse } from '../../../api/generated';
import { formatQuantity, rateUnit } from '../../../shared/format/format';
import { FrNumberPipe, PowerPipe, RatePipe } from '../../../shared/format/format.pipes';

/** Libellé d'un goulot d'un plan maximisé (D-78). */
const BOTTLENECK_LABELS: Record<BottleneckDto['kind'], string> = {
  CAP: 'plafond atteint',
  FORBIDDEN_SURPLUS: 'surplus interdit',
};

/**
 * Les 4 cartes d'indicateurs du plan (D-35) : machines, puissance, ressources brutes, sous-produits ; en tête, pour un
 * plan maximisé, le débit maximal obtenu et les goulots qui le limitent (D-78, D-80). La proportion envoyée valant 1,
 * λ est ce débit même : il n'est pas répété.
 */
@Component({
  selector: 'app-summary-cards',
  imports: [FrNumberPipe, PowerPipe, RatePipe],
  templateUrl: './summary-cards.html',
  styleUrl: './summary-cards.scss',
})
export class SummaryCards {
  readonly plan = input.required<PlanResponse>();

  protected readonly maximised = computed(() => this.plan().mode === 'MAXIMISE');

  /** Débit obtenu de chaque objectif, sans afficher 0 pour un très petit débit (D-82). */
  protected readonly maxima = computed(() =>
    this.plan().targets.map(target => ({
      id: target.id,
      name: target.item.name,
      rate: `${formatQuantity(target.ratePerMinute)} ${rateUnit(target.item.form)}`,
    })),
  );

  protected readonly bottlenecks = computed(() =>
    this.plan().bottlenecks.map(bottleneck => ({
      id: `${bottleneck.kind}:${bottleneck.item.id}`,
      name: bottleneck.item.name,
      label: BOTTLENECK_LABELS[bottleneck.kind],
    })),
  );
}
