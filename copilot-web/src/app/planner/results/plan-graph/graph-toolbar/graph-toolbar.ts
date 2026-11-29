import { Component, input, model, output } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatIcon } from '@angular/material/icon';
import { MatTooltip } from '@angular/material/tooltip';

import type { Orientation } from '../plan-layout';

/**
 * Barre flottante du graphe (D-42) : zoom arrière, zoom avant, ajuster, puis orientation, et le bouton de la
 * mini-carte quand elle est proposée (D-91).
 */
@Component({
  selector: 'app-graph-toolbar',
  imports: [MatButtonToggle, MatButtonToggleGroup, MatIcon, MatIconButton, MatTooltip],
  templateUrl: './graph-toolbar.html',
  styleUrl: './graph-toolbar.scss',
})
export class GraphToolbar {
  readonly orientation = model.required<Orientation>();
  /** L'ajustement propose la mini-carte : le bouton qui la masque est montré (D-91). */
  readonly minimapOffered = input(false);
  readonly minimapHidden = model(false);
  readonly zoomOut = output();
  readonly zoomIn = output();
  readonly fit = output();
}
