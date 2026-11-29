import { Component, computed, input, model, output } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatIcon } from '@angular/material/icon';
import { MatTooltip } from '@angular/material/tooltip';

import type { Orientation } from '../plan-layout';

/**
 * Barre flottante du graphe (D-42) : zoom arrière, zoom avant, ajuster, puis orientation, et le bouton de la
 * mini-carte (D-91), inactif quand elle n'est pas proposée (D-93).
 */
@Component({
  selector: 'app-graph-toolbar',
  imports: [MatButtonToggle, MatButtonToggleGroup, MatIcon, MatIconButton, MatTooltip],
  templateUrl: './graph-toolbar.html',
  styleUrl: './graph-toolbar.scss',
})
export class GraphToolbar {
  readonly orientation = model.required<Orientation>();
  /** L'ajustement propose la mini-carte : son bouton est actif (D-91) ; sinon il reste, inactif (D-93). */
  readonly minimapOffered = input(false);
  readonly minimapHidden = model(false);
  readonly zoomOut = output();
  readonly zoomIn = output();
  readonly fit = output();

  protected readonly minimapTooltip = computed(() =>
    this.minimapOffered() ? 'Mini-carte (m)' : "Mini-carte proposée quand le plan ne tient pas à l'écran",
  );

  /** Un bouton `disabledInteractive` reçoit encore les clics : rien à faire tant que la mini-carte n'est pas proposée. */
  protected toggleMinimap(): void {
    if (this.minimapOffered()) {
      this.minimapHidden.update((hidden) => !hidden);
    }
  }
}
