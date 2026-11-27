import { Component, computed, inject, signal } from '@angular/core';
import { FormField, disabled, form, submit, validate } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButton } from '@angular/material/button';
import { MatOption } from '@angular/material/core';
import { MatError, MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';

import type { PlanRequestDto } from '../../../api/generated';
import { filterByName, searchKey } from '../../../shared/format/search';
import { formatNumber } from '../../../shared/format/format';
import { ProblemBanner } from '../../../shared/problem-banner/problem-banner';
import { PlannerState } from '../../planner-state';
import { AlternateRecipes } from '../alternate-recipes/alternate-recipes';

/** Bornes du débit d'un objectif, alignées sur le serveur (D-17). */
const MIN_RATE = 1e-6;
const MAX_RATE = 1e9;

/** Chemins JSON des erreurs de champ d'un 400 que le panneau sait placer sous un champ (D-36). */
export const ITEM_FIELD = 'targets[0].itemId';
export const RATE_FIELD = 'targets[0].ratePerMinute';
export const ALTERNATES_FIELD_PREFIX = 'alternateRecipeIds';

interface Objective {
  /** Nom tapé ou choisi dans l'autocomplétion ; l'item est retrouvé par son nom. */
  itemName: string;
  /** Débit voulu ; NaN tant que le champ est vide. */
  rate: number;
  alternatesEnabled: boolean;
  alternateIds: string[];
}

const empty = (): Objective => ({ itemName: '', rate: NaN, alternatesEnabled: false, alternateIds: [] });

/** 0,000001 : formatNumber arrondirait la borne basse à 0. */
const MIN_RATE_TEXT = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 6 }).format(MIN_RATE);

/** Panneau Objectif (D-32, D-34) : item, débit, recettes alternatives, Réinitialiser et Calculer. */
@Component({
  selector: 'app-objective-panel',
  imports: [
    AlternateRecipes,
    FormField,
    MatAutocomplete,
    MatAutocompleteTrigger,
    MatButton,
    MatError,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatSuffix,
    ProblemBanner,
  ],
  templateUrl: './objective-panel.html',
  styleUrl: './objective-panel.scss',
})
export class ObjectivePanel {
  protected readonly state = inject(PlannerState);

  private readonly items = computed(() => (this.state.items.hasValue() ? this.state.items.value() : []));
  protected readonly alternates = computed(() =>
    this.state.alternateRecipes.hasValue() ? this.state.alternateRecipes.value() : [],
  );

  protected readonly model = signal<Objective>(empty());

  /** Item dont le nom correspond exactement (sans accents ni casse) à la saisie. */
  protected readonly selectedItem = computed(() => {
    const key = searchKey(this.model().itemName);
    return key ? this.items().find(item => searchKey(item.name) === key) : undefined;
  });

  protected readonly unit = computed(() => {
    const form = this.selectedItem()?.form;
    return form === undefined || form === 'SOLID' ? '/min' : 'm³/min';
  });

  protected readonly itemOptions = computed(() => filterByName(this.items(), this.model().itemName).slice(0, 50));

  protected readonly relevantItemIds = computed(() => {
    const ids = new Set(this.state.planItemIds());
    const item = this.selectedItem();
    if (item) {
      ids.add(item.id);
    }
    return ids;
  });

  protected readonly alternatesServerError = computed(
    () => Object.entries(this.state.fieldErrors()).find(([field]) => field.startsWith(ALTERNATES_FIELD_PREFIX))?.[1],
  );

  protected readonly objective = form(this.model, path => {
    validate(path.itemName, ({ value }) => {
      if (!value().trim()) {
        return { kind: 'required', message: 'Choisis un item à produire.' };
      }
      const item = this.selectedItem();
      if (!item) {
        return { kind: 'unknown-item', message: 'Choisis un item de la liste.' };
      }
      return this.serverError(ITEM_FIELD, submitted => submitted?.targets[0]?.itemId === item.id);
    });
    validate(path.rate, ({ value }) => {
      const rate = value();
      if (!Number.isFinite(rate)) {
        return { kind: 'required', message: 'Indique un débit.' };
      }
      if (rate < MIN_RATE) {
        return { kind: 'min', message: `Le débit doit être d’au moins ${MIN_RATE_TEXT} ${this.unit()}.` };
      }
      if (rate > MAX_RATE) {
        return { kind: 'max', message: `Le débit doit être d’au plus ${formatNumber(MAX_RATE)} ${this.unit()}.` };
      }
      return this.serverError(RATE_FIELD, submitted => submitted?.targets[0]?.ratePerMinute === rate);
    });
    disabled(path.alternateIds, ({ valueOf }) => !valueOf(path.alternatesEnabled));
  });

  protected onSubmit(event: Event): void {
    event.preventDefault();
    submit(this.objective, async () => {
      const item = this.selectedItem();
      if (!item) {
        return;
      }
      const { rate, alternatesEnabled, alternateIds } = this.model();
      const request: PlanRequestDto = { targets: [{ itemId: item.id, ratePerMinute: rate }] };
      if (alternatesEnabled) {
        request.alternateRecipeIds = [...alternateIds];
      }
      this.state.calculate(request);
    });
  }

  protected reset(): void {
    this.objective().reset(empty());
    this.state.reset();
  }

  /** Erreur de champ du serveur, montrée tant que la valeur du champ est celle qui a été soumise. */
  private serverError(field: string, stillSubmitted: (submitted: PlanRequestDto | undefined) => boolean) {
    const message = this.state.fieldErrors()[field];
    return message && stillSubmitted(this.state.submitted()) ? { kind: 'server', message } : undefined;
  }
}
