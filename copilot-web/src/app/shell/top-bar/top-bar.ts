import { Component, computed, inject } from '@angular/core';
import { MatIcon } from '@angular/material/icon';

import { PlannerState } from '../../planner/planner-state';

/** Barre du haut : nom de l'application et état des données du jeu (D-35). */
@Component({
  selector: 'app-top-bar',
  imports: [MatIcon],
  templateUrl: './top-bar.html',
  styleUrl: './top-bar.scss',
})
export class TopBar {
  private readonly state = inject(PlannerState);

  protected readonly failed = this.state.catalogFailed;

  protected readonly badge = computed(() => {
    if (this.state.catalogFailed()) {
      return 'Données du jeu indisponibles';
    }
    const count = this.state.itemsCount();
    return count === undefined ? 'Données du jeu…' : `Données du jeu · ${count} items`;
  });
}
