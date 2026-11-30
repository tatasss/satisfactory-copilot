import { Component, computed, input } from '@angular/core';

import type { FactoryIdCountDto, FactoryIgnoredDto } from '../../api/generated';

const plural = (count: number, noun: string) => `${count} ${noun}${count > 1 ? 's' : ''}`;

/** « Recette Recipe_X_C : 2 machines » : l'id absent du catalogue et le nombre de machines concernées. */
const detail = (kind: string, entry: FactoryIdCountDto) => `${kind} ${entry.name ?? entry.id} : ${plural(entry.count, 'machine')}`;

/**
 * Ligne discrète en bas de « Mon usine » (D-121) : ce que le catalogue ne connaît pas (recettes, machines, schematics),
 * ignoré et compté sans faire échouer le calcul. Dépliable pour voir les ids (extension du jeu, mods). Les machines
 * sans recette ne sont pas ici : elles se lisent sous le bloc des machines sous-utilisées.
 */
@Component({
  selector: 'app-ignored-summary',
  templateUrl: './ignored-summary.html',
  styleUrl: './ignored-summary.scss',
})
export class IgnoredSummary {
  readonly ignored = input.required<FactoryIgnoredDto>();

  protected readonly summary = computed(() => {
    const { unknownRecipes, unknownMachines, unknownSchematics } = this.ignored();
    const parts = [
      unknownRecipes.length > 0 ? plural(unknownRecipes.length, 'recette') : '',
      unknownMachines.length > 0 ? plural(unknownMachines.length, 'machine') : '',
      unknownSchematics > 0 ? plural(unknownSchematics, 'schematic') : '',
    ].filter(part => part !== '');
    return parts.length === 0 ? '' : `Absents du catalogue, ignorés : ${parts.join(', ')}`;
  });

  protected readonly details = computed(() => {
    const { unknownRecipes, unknownMachines, unknownSchematics } = this.ignored();
    return [
      ...unknownRecipes.map(entry => detail('Recette', entry)),
      ...unknownMachines.map(entry => detail('Machine', entry)),
      ...(unknownSchematics > 0 ? [plural(unknownSchematics, 'schematic')] : []),
    ];
  });
}
