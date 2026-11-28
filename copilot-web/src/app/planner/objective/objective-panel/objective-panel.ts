import { Component, computed, inject, linkedSignal } from '@angular/core';
import { FormField, applyEach, disabled, form, submit, validate } from '@angular/forms/signals';
import { MatAutocomplete, MatAutocompleteTrigger } from '@angular/material/autocomplete';
import { MatButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatOption } from '@angular/material/core';
import { MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle } from '@angular/material/expansion';
import { MatError, MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';

import type { PlanRequestDto, ResourceDto } from '../../../api/generated';
import { FrNumberPipe, RateUnitPipe } from '../../../shared/format/format.pipes';
import { filterByName, searchKey } from '../../../shared/format/search';
import { formatNumber, rateUnit } from '../../../shared/format/format';
import { ProblemBanner } from '../../../shared/problem-banner/problem-banner';
import { ALTERNATES_FIELD_PREFIX, ITEM_FIELD, RATE_FIELD, isLimitRateField, limitRateField } from '../../field-paths';
import { PlannerState } from '../../planner-state';
import { AlternateRecipes } from '../alternate-recipes/alternate-recipes';

/** Bornes du débit (ou de la proportion) d'un objectif, alignées sur le serveur (D-17). */
const MIN_RATE = 1e-6;
const MAX_RATE = 1e9;
/** Borne haute d'un plafond saisi, alignée sur le serveur (D-75). */
const MAX_LIMIT = 1e6;

/** Plafond saisi pour une source de `GET /api/resources` ; NaN tant que le champ est vide (maximum de la carte). */
interface LimitRow {
  itemId: string;
  rate: number;
}

interface Objective {
  /** Nom tapé ou choisi dans l'autocomplétion ; l'item est retrouvé par son nom. */
  itemName: string;
  /** Débit voulu (Débit fixe) ou proportion (Maximiser) ; NaN tant que le champ est vide. */
  rate: number;
  alternatesEnabled: boolean;
  alternateIds: string[];
  /** Une ligne par ressource, dans l'ordre reçu. */
  limits: LimitRow[];
}

const emptyLimits = (resources: ResourceDto[]): LimitRow[] =>
  resources.map(resource => ({ itemId: resource.item.id, rate: NaN }));

const empty = (resources: ResourceDto[]): Objective => ({
  itemName: '',
  rate: NaN,
  alternatesEnabled: false,
  alternateIds: [],
  limits: emptyLimits(resources),
});

/** 0,000001 : formatNumber arrondirait la borne basse à 0. */
const MIN_RATE_TEXT = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 6 }).format(MIN_RATE);

/**
 * Panneau Objectif (D-32, D-34, D-76, D-77) : mode, item, débit ou proportion, recettes alternatives, plafonds des
 * ressources, Réinitialiser et Calculer.
 */
@Component({
  selector: 'app-objective-panel',
  imports: [
    AlternateRecipes,
    FormField,
    FrNumberPipe,
    MatAutocomplete,
    MatAutocompleteTrigger,
    MatButton,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatError,
    MatExpansionPanel,
    MatExpansionPanelHeader,
    MatExpansionPanelTitle,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatSuffix,
    ProblemBanner,
    RateUnitPipe,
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
  protected readonly resources = computed(() => (this.state.resources.hasValue() ? this.state.resources.value() : []));

  protected readonly maximise = computed(() => this.state.mode() === 'MAXIMISE');

  /** Le formulaire ; ses lignes de plafonds suivent les ressources reçues et gardent les valeurs déjà saisies. */
  protected readonly model = linkedSignal<ResourceDto[], Objective>({
    source: this.resources,
    computation: (resources, previous) => {
      const current = previous?.value ?? empty([]);
      const typed = new Map(current.limits.map(row => [row.itemId, row.rate]));
      return {
        ...current,
        limits: resources.map(resource => ({ itemId: resource.item.id, rate: typed.get(resource.item.id) ?? NaN })),
      };
    },
  });

  /** Item dont le nom correspond exactement (sans accents ni casse) à la saisie. */
  protected readonly selectedItem = computed(() => {
    const key = searchKey(this.model().itemName);
    return key ? this.items().find(item => searchKey(item.name) === key) : undefined;
  });

  protected readonly unit = computed(() => rateUnit(this.selectedItem()?.form ?? 'SOLID'));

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

  /** En-tête de « Mes ressources » : « Mes ressources · 2 plafonds » quand des plafonds sont saisis. */
  protected readonly resourcesTitle = computed(() => {
    const count = this.model().limits.filter(row => Number.isFinite(row.rate)).length;
    return count === 0 ? 'Mes ressources' : `Mes ressources · ${count} plafond${count > 1 ? 's' : ''}`;
  });

  /**
   * Section « Mes ressources » dépliée : repliée au départ, dépliée d'office à chaque réponse où le serveur refuse un
   * plafond, pour que son erreur soit visible ; l'utilisateur la replie ou la déplie librement ensuite. La source est
   * l'objet des erreurs lui-même, nouveau à chaque réponse : deux refus de suite rouvrent tous deux la section.
   */
  protected readonly resourcesOpen = linkedSignal<Record<string, string>, boolean>({
    source: this.state.fieldErrors,
    computation: (errors, previous) =>
      Object.keys(errors).some(isLimitRateField) || (previous?.value ?? false),
  });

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
      const maximise = this.maximise();
      if (!Number.isFinite(rate)) {
        return { kind: 'required', message: maximise ? 'Indique une proportion.' : 'Indique un débit.' };
      }
      if (rate < MIN_RATE) {
        return {
          kind: 'min',
          message: maximise
            ? `La proportion doit être d’au moins ${MIN_RATE_TEXT}.`
            : `Le débit doit être d’au moins ${MIN_RATE_TEXT} ${this.unit()}.`,
        };
      }
      if (rate > MAX_RATE) {
        return {
          kind: 'max',
          message: maximise
            ? `La proportion doit être d’au plus ${formatNumber(MAX_RATE)}.`
            : `Le débit doit être d’au plus ${formatNumber(MAX_RATE)} ${this.unit()}.`,
        };
      }
      return this.serverError(RATE_FIELD, submitted => submitted?.targets[0]?.ratePerMinute === rate);
    });
    disabled(path.alternateIds, ({ valueOf }) => !valueOf(path.alternatesEnabled));
    applyEach(path.limits, row => {
      validate(row.rate, ({ value, valueOf }) => {
        const rate = value();
        if (!Number.isFinite(rate)) {
          return undefined;
        }
        const itemId = valueOf(row.itemId);
        if (rate < 0 || rate > MAX_LIMIT) {
          const itemForm = this.resources().find(resource => resource.item.id === itemId)?.item.form ?? 'SOLID';
          return {
            kind: 'range',
            message: `Le plafond doit être compris entre 0 et ${formatNumber(MAX_LIMIT)} ${rateUnit(itemForm)}.`,
          };
        }
        return this.limitServerError(itemId, rate);
      });
    });
  });

  protected onSubmit(event: Event): void {
    event.preventDefault();
    if (this.objective.limits().invalid()) {
      this.resourcesOpen.set(true);
    }
    submit(this.objective, async () => {
      const item = this.selectedItem();
      if (!item) {
        return;
      }
      const { rate, alternatesEnabled, alternateIds, limits } = this.model();
      const request: PlanRequestDto = {
        targets: [{ itemId: item.id, ratePerMinute: rate }],
        resourceLimits: limits.map(row => ({ itemId: row.itemId, ratePerMinute: row.rate })),
      };
      if (alternatesEnabled) {
        request.alternateRecipeIds = [...alternateIds];
      }
      this.state.calculate(request);
    });
  }

  protected reset(): void {
    this.objective().reset(empty(this.resources()));
    this.resourcesOpen.set(false);
    this.state.reset();
  }

  /** Erreur de champ du serveur, montrée tant que la valeur du champ est celle qui a été soumise. */
  private serverError(field: string, stillSubmitted: (submitted: PlanRequestDto | undefined) => boolean) {
    const message = this.state.fieldErrors()[field];
    return message && stillSubmitted(this.state.submitted()) ? { kind: 'server', message } : undefined;
  }

  /**
   * Erreur du serveur sur un plafond : son chemin suit la position dans `resourceLimits` envoyé, où seuls les plafonds
   * remplis figurent, et non la ligne affichée.
   */
  private limitServerError(itemId: string, rate: number) {
    const sent = this.state.submitted()?.resourceLimits ?? [];
    const index = sent.findIndex(limit => limit.itemId === itemId);
    if (index < 0) {
      return undefined;
    }
    return this.serverError(limitRateField(index), () => sent[index].ratePerMinute === rate);
  }
}
