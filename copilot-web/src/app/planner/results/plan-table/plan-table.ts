import { Component, input } from '@angular/core';
import {
  MatCell,
  MatCellDef,
  MatColumnDef,
  MatFooterCell,
  MatFooterCellDef,
  MatFooterRow,
  MatFooterRowDef,
  MatHeaderCell,
  MatHeaderCellDef,
  MatHeaderRow,
  MatHeaderRowDef,
  MatRow,
  MatRowDef,
  MatTable,
} from '@angular/material/table';

import type { PlanResponse } from '../../../api/generated';
import { FrNumberPipe, FrPercentPipe, PowerPipe, RatePipe } from '../../../shared/format/format.pipes';

/** Vue Tableau du plan (D-35) : une ligne par étape, dans l'ordre de la réponse (D-21), et une ligne Total. */
@Component({
  selector: 'app-plan-table',
  imports: [
    FrNumberPipe,
    FrPercentPipe,
    MatCell,
    MatCellDef,
    MatColumnDef,
    MatFooterCell,
    MatFooterCellDef,
    MatFooterRow,
    MatFooterRowDef,
    MatHeaderCell,
    MatHeaderCellDef,
    MatHeaderRow,
    MatHeaderRowDef,
    MatRow,
    MatRowDef,
    MatTable,
    PowerPipe,
    RatePipe,
  ],
  templateUrl: './plan-table.html',
  styleUrl: './plan-table.scss',
})
export class PlanTable {
  readonly plan = input.required<PlanResponse>();

  protected readonly columns = ['machine', 'recipe', 'count', 'clock', 'production', 'power'];
}
