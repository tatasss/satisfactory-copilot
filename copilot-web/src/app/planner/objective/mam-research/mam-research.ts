import { Component, computed, input, model } from '@angular/core';
import { FieldTree } from '@angular/forms/signals';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle } from '@angular/material/expansion';

import type { MamTreeDto } from '../../../api/generated';

/**
 * Section repliable « Recherches du MAM » (D-99, D-101) : une case par recherche proposée, groupée par arbre dans
 * l'ordre reçu, avec en dessous les recettes qu'elle rend utilisables. Une recherche ne coche pas celles qui la
 * précèdent (D-94). Le champ des recherches cochées et l'état replié appartiennent au panneau Objectif, comme pour
 * « Mes ressources » (D-84).
 */
@Component({
  selector: 'app-mam-research',
  imports: [MatCheckbox, MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle],
  templateUrl: './mam-research.html',
  styleUrl: './mam-research.scss',
})
export class MamResearch {
  readonly trees = input.required<MamTreeDto[]>();
  readonly selected = input.required<FieldTree<string[]>>();
  readonly open = model(false);

  protected readonly checked = computed(() => new Set(this.selected()().value()));

  /**
   * Noms des recettes de chaque recherche, pour le texte sous sa case ; absent quand il répéterait le nom de la
   * recherche (« Poudre noire » débloque « Poudre noire »), qui serait lu et affiché deux fois.
   */
  protected readonly recipeNames = computed(
    () =>
      new Map(
        this.trees().flatMap(tree =>
          tree.researches
            .map(research => [research.id, research.recipes.map(recipe => recipe.name).join(', ')] as const)
            .filter(([id, names]) => names !== tree.researches.find(research => research.id === id)?.name),
        ),
      ),
  );

  /** En-tête : « Recherches du MAM · 2 cochées » dès qu'une case est cochée. */
  protected readonly title = computed(() => {
    const count = this.checked().size;
    return count === 0 ? 'Recherches du MAM' : `Recherches du MAM · ${count} cochée${count > 1 ? 's' : ''}`;
  });

  protected toggle(id: string, checked: boolean): void {
    this.selected()().value.update(ids =>
      checked ? (ids.includes(id) ? ids : [...ids, id]) : ids.filter(selected => selected !== id),
    );
  }
}
