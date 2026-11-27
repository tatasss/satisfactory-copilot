import { Component, input } from '@angular/core';

import type { PlanResponse } from '../../../api/generated';
import { FrNumberPipe, PowerPipe, RatePipe } from '../../../shared/format/format.pipes';

/** Les 4 cartes d'indicateurs du plan (D-35) : machines, puissance, ressources brutes, sous-produits. */
@Component({
  selector: 'app-summary-cards',
  imports: [FrNumberPipe, PowerPipe, RatePipe],
  templateUrl: './summary-cards.html',
  styleUrl: './summary-cards.scss',
})
export class SummaryCards {
  readonly plan = input.required<PlanResponse>();
}
