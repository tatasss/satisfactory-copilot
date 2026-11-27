import { Component, input } from '@angular/core';
import { MatIcon } from '@angular/material/icon';

import type { ByProductDto } from '../../../api/generated';
import { FrNumberPipe, RatePipe } from '../../../shared/format/format.pipes';

/** Une alerte par sous-produit envoyé à l'AWESOME Sink (D-18, D-35) ; rien sans sous-produit. */
@Component({
  selector: 'app-byproduct-alerts',
  imports: [FrNumberPipe, MatIcon, RatePipe],
  templateUrl: './byproduct-alerts.html',
  styleUrl: './byproduct-alerts.scss',
})
export class ByproductAlerts {
  readonly byProducts = input.required<ByProductDto[]>();
}
