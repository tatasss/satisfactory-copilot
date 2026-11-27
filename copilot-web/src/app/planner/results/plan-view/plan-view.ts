import { Component, input, signal } from '@angular/core';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatProgressBar } from '@angular/material/progress-bar';

import type { PlanResponse } from '../../../api/generated';
import { GraphPlaceholder } from '../graph-placeholder/graph-placeholder';
import { PlanTable } from '../plan-table/plan-table';

type ViewMode = 'graph' | 'table';

/** Panneau du plan : titre, bascule Graphe / Tableau (Tableau par défaut, le graphe est à venir) et progression. */
@Component({
  selector: 'app-plan-view',
  imports: [GraphPlaceholder, MatButtonToggle, MatButtonToggleGroup, MatProgressBar, PlanTable],
  templateUrl: './plan-view.html',
  styleUrl: './plan-view.scss',
})
export class PlanView {
  readonly plan = input.required<PlanResponse>();
  /** Objectif soumis, déjà formaté : « 5 Ordinateur(s) /min ». */
  readonly title = input.required<string>();
  /** Un calcul est en cours : le plan affiché est le précédent. */
  readonly busy = input(false);

  protected readonly mode = signal<ViewMode>('table');
}
