import { Component, computed, input, linkedSignal, signal } from '@angular/core';
import { FieldTree, FormField } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteSelectedEvent, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButton } from '@angular/material/button';
import { MatChipListbox, MatChipOption } from '@angular/material/chips';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatOption } from '@angular/material/core';
import { MatSlideToggle } from '@angular/material/slide-toggle';

import type { AlternateRecipeDto } from '../../../api/generated';
import { filterByName } from '../../../shared/format/search';

/** Nombre de chips montrées quand la liste est repliée (D-69). */
export const FOLDED_CHIP_COUNT = 6;

/**
 * Chips visibles (D-69) : toutes si la liste est dépliée, sinon les `count` premières, plus celles de `keptIds` placées
 * au-delà, dans l'ordre d'origine. Cocher une chip visible ne déplace donc rien ; `keptIds` contient au moins les
 * chips cochées, qui ne sont jamais cachées.
 */
export function foldChips<T extends { id: string }>(
  proposed: readonly T[],
  keptIds: ReadonlySet<string>,
  expanded: boolean,
  count: number = FOLDED_CHIP_COUNT,
): T[] {
  return expanded ? [...proposed] : proposed.filter((chip, index) => index < count || keptIds.has(chip.id));
}

/**
 * Switch et chips des recettes alternatives (D-34). Le switch active les alternatives ; désactivé, les chips restent
 * visibles mais grisées et la sélection est gardée. Les chips proposées sont les alternatives dont le produit
 * principal est l'objectif ou un item du dernier plan, plus celles déjà cochées ; le champ ajoute les autres. Une
 * longue liste est repliée sur ses premières chips, avec un bouton pour la déplier (D-69).
 */
@Component({
  selector: 'app-alternate-recipes',
  imports: [
    FormField,
    MatAutocomplete,
    MatAutocompleteTrigger,
    MatButton,
    MatChipListbox,
    MatChipOption,
    MatFormField,
    MatInput,
    MatLabel,
    MatOption,
    MatSlideToggle,
  ],
  templateUrl: './alternate-recipes.html',
  styleUrl: './alternate-recipes.scss',
})
export class AlternateRecipes {
  readonly enabled = input.required<FieldTree<boolean>>();
  readonly selected = input.required<FieldTree<string[]>>();
  readonly alternates = input.required<AlternateRecipeDto[]>();
  /** Objectif et items du dernier plan : leurs alternatives sont proposées en chips. */
  readonly relevantItemIds = input.required<ReadonlySet<string>>();
  readonly serverError = input<string | undefined>(undefined);

  protected readonly query = signal('');

  protected readonly proposed = computed(() => {
    const relevant = this.relevantItemIds();
    const selected = new Set(this.selected()().value());
    return this.alternates().filter(recipe => {
      const mainProduct = recipe.outputs[0]?.item.id;
      return selected.has(recipe.id) || (mainProduct !== undefined && relevant.has(mainProduct));
    });
  });

  /** Liste dépliée : état local, gardé d'un plan à l'autre. */
  protected readonly expanded = signal(false);

  /**
   * Chips gardées visibles au-delà du repli : les cochées, et celles qui l'ont été depuis le dernier repli. Une chip
   * décochée reste ainsi sous le pointeur et garde le focus clavier ; un clic sur « Réduire la liste » la range.
   */
  private readonly kept = linkedSignal<readonly string[], ReadonlySet<string>>({
    source: () => this.selected()().value(),
    computation: (ids, previous) => new Set([...(previous?.value ?? []), ...ids]),
  });

  protected readonly visible = computed(() => foldChips(this.proposed(), this.kept(), this.expanded()));

  /** Chips cachées par le repli : elles le resteraient si on repliait la liste maintenant. */
  protected readonly hiddenCount = computed(
    () => this.proposed().length - foldChips(this.proposed(), this.kept(), false).length,
  );

  /** Le libellé dit l'action, sans `aria-expanded` : « Réduire la liste, développé » serait ambigu. */
  protected readonly foldLabel = computed(() => {
    const hidden = this.hiddenCount();
    if (this.expanded()) {
      return 'Réduire la liste';
    }
    return hidden === 1 ? 'Voir 1 autre' : `Voir les ${hidden} autres`;
  });

  protected toggleFold(): void {
    if (this.expanded()) {
      this.kept.set(new Set(this.selected()().value()));
    }
    this.expanded.update(expanded => !expanded);
  }

  protected readonly addable = computed(() => {
    const proposed = new Set(this.proposed().map(recipe => recipe.id));
    const others = this.alternates().filter(recipe => !proposed.has(recipe.id));
    return filterByName(others, this.query());
  });

  /** Le champ sert à chercher, pas à afficher : un choix le vide au lieu d'y écrire l'id de la recette. */
  protected readonly clearOnSelect = () => '';

  protected add(event: MatAutocompleteSelectedEvent): void {
    const id = event.option.value as string;
    this.selected()().value.update(ids => (ids.includes(id) ? ids : [...ids, id]));
    this.query.set('');
    event.option.deselect();
  }

  protected onQuery(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }
}
