import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { FieldTree, FormField } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteSelectedEvent, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButton } from '@angular/material/button';
import { MatChip, MatChipListbox, MatChipOption, MatChipSet } from '@angular/material/chips';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatOption } from '@angular/material/core';
import { MatSlideToggle } from '@angular/material/slide-toggle';

import type { AlternateRecipeDto, RecipeRefDto } from '../../../api/generated';
import { filterByName } from '../../../shared/format/search';

/** Nombre de chips montrées quand la liste est repliée (D-69). */
export const FOLDED_CHIP_COUNT = 6;

/**
 * Chips visibles (D-69, D-109) : toutes si la liste est dépliée, sinon les `count` premières de celles qui comptent dans
 * la fenêtre (`inWindow`), plus celles de `keptIds`, où qu'elles soient, dans l'ordre d'origine. Cocher une chip visible
 * ne déplace donc rien, et une chip gardée hors fenêtre (une alternative ajoutée par le champ) ne pousse aucune autre
 * sous le repli ; `keptIds` contient au moins les chips cochées, qui ne sont jamais cachées.
 */
export function foldChips<T extends { id: string }>(
  proposed: readonly T[],
  keptIds: ReadonlySet<string>,
  expanded: boolean,
  inWindow: (chip: T) => boolean = () => true,
  count: number = FOLDED_CHIP_COUNT,
): T[] {
  if (expanded) {
    return [...proposed];
  }
  let counted = 0;
  return proposed.filter(chip => {
    const shown = inWindow(chip) && counted++ < count;
    return shown || keptIds.has(chip.id);
  });
}

/**
 * Switch et chips des recettes alternatives (D-34). Le switch active les alternatives ; désactivé, les chips restent
 * visibles mais grisées et la sélection est gardée. Les chips proposées sont les alternatives dont le produit
 * principal est l'objectif ou un item du dernier plan, plus celles déjà cochées ; le champ ajoute les autres. Une
 * longue liste est repliée sur ses premières chips, avec un bouton pour la déplier (D-69). Les alternatives qu'une
 * recherche du MAM cochée accorde sont utilisées par le plan sans être cochées : elles sortent de la liste et du champ
 * pour un groupe à part, surligné et inactif, toujours visible (D-100).
 */
@Component({
  selector: 'app-alternate-recipes',
  imports: [
    FormField,
    MatAutocomplete,
    MatAutocompleteTrigger,
    MatButton,
    MatChip,
    MatChipListbox,
    MatChipOption,
    MatChipSet,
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
  /**
   * Alternatives qu'une recherche du MAM cochée accorde (D-100), avec le nom que donne `GET /api/mam-research` : le
   * groupe s'affiche même si la liste des alternatives manque.
   */
  readonly granted = input<readonly RecipeRefDto[]>([]);

  private readonly grantedIds = computed(() => new Set(this.granted().map(recipe => recipe.id)));

  /**
   * Le groupe « Acquises » : les alternatives accordées qui ne sont pas dans la liste. Une alternative cochée à la main
   * reste dans la liste tant que le switch est actif (hors de la liste, la chip-listbox la retirerait de la sélection au
   * prochain clic) ; switch coupé, la liste est inactive et ne touche pas à la sélection, et la chip passe dans le
   * groupe, puisque le plan l'utilise quand même (D-100).
   */
  protected readonly grantedShown = computed(() => {
    const inList = new Set(this.proposed().map(recipe => recipe.id));
    return this.granted().filter(recipe => !inList.has(recipe.id));
  });

  protected readonly query = signal('');

  protected readonly proposed = computed(() => {
    const relevant = this.relevantItemIds();
    const selected = new Set(this.selected()().value());
    const granted = this.grantedIds();
    const enabled = this.enabled()().value();
    return this.alternates().filter(recipe => {
      if (granted.has(recipe.id) && !(enabled && selected.has(recipe.id))) {
        return false;
      }
      return selected.has(recipe.id) || this.isRelevant(recipe, relevant);
    });
  });

  /** Alternative de l'objectif ou d'un item du plan (D-34) ; seules celles-là comptent dans la fenêtre du repli (D-109). */
  private isRelevant(recipe: AlternateRecipeDto, relevant: ReadonlySet<string>): boolean {
    const mainProduct = recipe.outputs[0]?.item.id;
    return mainProduct !== undefined && relevant.has(mainProduct);
  }

  private readonly inWindow = computed(() => {
    const relevant = this.relevantItemIds();
    return (recipe: AlternateRecipeDto) => this.isRelevant(recipe, relevant);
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

  protected readonly visible = computed(() =>
    foldChips(this.proposed(), this.kept(), this.expanded(), this.inWindow()),
  );

  /** Chips cachées par le repli : elles le resteraient si on repliait la liste maintenant. */
  protected readonly hiddenCount = computed(
    () => this.proposed().length - foldChips(this.proposed(), this.kept(), false, this.inWindow()).length,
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

  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly injector = inject(Injector);
  private readonly listbox = viewChild(MatChipListbox);
  private readonly addInput = viewChild<ElementRef<HTMLInputElement>>('addInput');

  /**
   * Une alternative accordée qu'on décoche quitte la liste pour le groupe « Acquises » : sa chip disparaît avec le
   * focus. Il revient alors à la liste, ou au champ d'ajout si elle est vide.
   */
  protected keepFocus(): void {
    afterNextRender(
      () => {
        const active = document.activeElement;
        if (active && active !== document.body && this.host.nativeElement.contains(active)) {
          return;
        }
        if (this.visible().length > 0) {
          this.listbox()?.focus();
        } else {
          this.addInput()?.nativeElement.focus();
        }
      },
      { injector: this.injector },
    );
  }

  protected readonly addable = computed(() => {
    const proposed = new Set(this.proposed().map(recipe => recipe.id));
    const granted = this.grantedIds();
    const others = this.alternates().filter(recipe => !proposed.has(recipe.id) && !granted.has(recipe.id));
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
