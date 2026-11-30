import { Component, computed, inject } from '@angular/core';
import { MatIcon } from '@angular/material/icon';
import { RouterLink, RouterLinkActive } from '@angular/router';

import { CatalogState } from '../../shared/catalog/catalog-state';

/**
 * Barre du haut : nom de l'application, navigation entre les deux écrans (D-120) et état des données du jeu (D-35).
 * Elle ne fait que des liens : `shell/` n'importe jamais `planner/` ni `factory/`, chargés en lazy (D-31).
 */
@Component({
  selector: 'app-top-bar',
  imports: [MatIcon, RouterLink, RouterLinkActive],
  templateUrl: './top-bar.html',
  styleUrl: './top-bar.scss',
})
export class TopBar {
  private readonly catalog = inject(CatalogState);

  protected readonly failed = this.catalog.catalogFailed;

  protected readonly badge = computed(() => {
    if (this.catalog.catalogFailed()) {
      return 'Données du jeu indisponibles';
    }
    const count = this.catalog.itemsCount();
    return count === undefined ? 'Données du jeu…' : `Données du jeu · ${count} items`;
  });
}
