import { Component, input, signal } from '@angular/core';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatProgressBar } from '@angular/material/progress-bar';

import type { PlanResponse } from '../../../api/generated';
import { PlanGraph } from '../plan-graph/plan-graph/plan-graph';
import { type Orientation } from '../plan-graph/plan-layout';
import { PlanTable } from '../plan-table/plan-table';

type ViewMode = 'graph' | 'table';

/** Panneau du plan : titre, bascule Graphe / Tableau (Graphe par défaut, comme la maquette) et progression. */
@Component({
  selector: 'app-plan-view',
  imports: [PlanGraph, MatButtonToggle, MatButtonToggleGroup, MatProgressBar, PlanTable],
  templateUrl: './plan-view.html',
  styleUrl: './plan-view.scss',
})
export class PlanView {
  readonly plan = input.required<PlanResponse>();
  /** Objectif soumis, déjà formaté : « 5 Ordinateur(s) /min ». */
  readonly title = input.required<string>();
  /** Un calcul est en cours : le plan affiché est le précédent. */
  readonly busy = input(false);

  protected readonly mode = signal<ViewMode>('graph');
  /** Orientation du graphe, gardée au passage par le Tableau et d'un plan à l'autre (D-42). */
  protected readonly orientation = signal<Orientation>('horizontal');
  /** Mini-carte masquée par l'utilisateur, gardée de la même façon (D-91). */
  protected readonly minimapHidden = signal(false);
}
