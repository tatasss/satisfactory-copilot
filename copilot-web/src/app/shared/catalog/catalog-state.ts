import { Service, computed } from '@angular/core';

import {
  alternateRecipesResource,
  itemsResource,
  mamResearchResource,
  resourcesResource,
} from '../../api/generated/@angular/common.gen';

/**
 * Catalogue du jeu (D-85) : items, recettes alternatives, sources plafonnables et recherches du MAM, lus une fois au
 * démarrage. Partagé
 * par la barre du haut et par les écrans ; il ne dépend d'aucun écran, pour que la barre n'emporte pas l'état d'un
 * écran chargé en lazy dans le bundle initial (D-31).
 */
@Service()
export class CatalogState {
  /** Tous les items, pour l'autocomplétion de l'objectif (D-23). */
  readonly items = itemsResource(() => ({}));
  /** Toutes les recettes alternatives, pour les chips (D-34). */
  readonly alternateRecipes = alternateRecipesResource(() => ({}));
  /** Sources plafonnables et leur maximum sur la carte, pour la section « Mes ressources » (D-77). */
  readonly resources = resourcesResource(() => ({}));
  /** Recherches du MAM proposées, groupées par arbre, pour la section « Recherches du MAM » (D-99). */
  readonly mamResearch = mamResearchResource(() => ({}));

  readonly itemsCount = computed(() => (this.items.hasValue() ? this.items.value().length : undefined));
  readonly alternatesCount = computed(() =>
    this.alternateRecipes.hasValue() ? this.alternateRecipes.value().length : undefined,
  );
  readonly catalogLoading = computed(
    () =>
      this.items.isLoading() ||
      this.alternateRecipes.isLoading() ||
      this.resources.isLoading() ||
      this.mamResearch.isLoading(),
  );
  readonly catalogFailed = computed(
    () =>
      this.items.status() === 'error' ||
      this.alternateRecipes.status() === 'error' ||
      this.resources.status() === 'error' ||
      this.mamResearch.status() === 'error',
  );

  /** Relit seulement les lectures du catalogue en erreur. */
  retryCatalog(): void {
    if (this.items.status() === 'error') {
      this.items.reload();
    }
    if (this.alternateRecipes.status() === 'error') {
      this.alternateRecipes.reload();
    }
    if (this.resources.status() === 'error') {
      this.resources.reload();
    }
    if (this.mamResearch.status() === 'error') {
      this.mamResearch.reload();
    }
  }
}
