import { Component, computed, input, model } from '@angular/core';
import { FieldTree, FormField } from '@angular/forms/signals';
import { MatExpansionPanel, MatExpansionPanelHeader, MatExpansionPanelTitle } from '@angular/material/expansion';
import { MatError, MatFormField, MatLabel, MatSuffix } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';

import type { ResourceDto } from '../../../api/generated';
import { FrNumberPipe, RateUnitPipe } from '../../../shared/format/format.pipes';

/** Plafond saisi pour une source de `GET /api/resources` ; NaN tant que le champ est vide (maximum de la carte). */
export interface LimitRow {
  itemId: string;
  rate: number;
}

/**
 * Section repliable « Mes ressources » (D-77, D-84) : une ligne de plafond par source, dans l'ordre reçu. Les
 * validations restent dans le formulaire du panneau Objectif, qui passe ici ses lignes ; l'état replié lui appartient
 * aussi, puisqu'il déplie la section à une erreur. Le maximum de la carte, en grisé, est aussi annoncé aux lecteurs
 * d'écran par un texte masqué relié au champ (D-83).
 */
@Component({
  selector: 'app-resource-limits',
  imports: [
    FormField,
    FrNumberPipe,
    MatError,
    MatExpansionPanel,
    MatExpansionPanelHeader,
    MatExpansionPanelTitle,
    MatFormField,
    MatInput,
    MatLabel,
    MatSuffix,
    RateUnitPipe,
  ],
  templateUrl: './resource-limits.html',
  styleUrl: './resource-limits.scss',
})
export class ResourceLimits {
  readonly limits = input.required<FieldTree<LimitRow[]>>();
  readonly resources = input.required<ResourceDto[]>();
  readonly open = model(false);

  /** En-tête : « Mes ressources · 2 plafonds » quand des plafonds sont saisis. */
  protected readonly title = computed(() => {
    const count = this.limits()().value().filter(row => Number.isFinite(row.rate)).length;
    return count === 0 ? 'Mes ressources' : `Mes ressources · ${count} plafond${count > 1 ? 's' : ''}`;
  });
}
