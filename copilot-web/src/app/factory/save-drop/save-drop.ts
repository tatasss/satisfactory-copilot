import { Component, ElementRef, Injector, inject, afterNextRender, computed, input, output, signal, viewChild } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';

import type { SavePhase } from '../../shared/savegame/save-state';

/** Texte de la région d'état, par phase de la lecture (D-120). */
const PHASE_TEXT: Record<SavePhase, string> = {
  idle: 'Aucune sauvegarde chargée.',
  reading: 'Lecture de la sauvegarde…',
  computing: 'Calcul du tableau…',
  ready: 'Tableau prêt.',
  error: 'Échec du chargement.',
};

/**
 * Dépôt de la sauvegarde (D-120) : un bouton qui ouvre le sélecteur de fichiers, ou un glisser-déposer sur la zone.
 * Le composant ne lit rien : il émet le fichier, `SaveState` le lit dans le navigateur. La région `role="status"` est
 * présente dès le départ pour que les lecteurs d'écran annoncent chaque changement d'état. Une fois la sauvegarde lue,
 * la zone se réduit à une barre d'une ligne (`compact`) qui garde le changement et le retrait de fichier.
 */
@Component({
  selector: 'app-save-drop',
  imports: [MatButton, MatIcon, MatProgressBar],
  templateUrl: './save-drop.html',
  styleUrl: './save-drop.scss',
})
export class SaveDrop {
  private readonly injector = inject(Injector);

  readonly phase = input.required<SavePhase>();
  readonly fileName = input<string>();
  /** Barre sur une ligne, une fois la sauvegarde lue : la page garde de la place pour le tableau. */
  readonly compact = input(false);

  /** Le fichier choisi ou déposé. */
  readonly chosen = output<File>();
  /** La sauvegarde est retirée de l'écran. */
  readonly cleared = output<void>();

  protected readonly dragging = signal(false);

  private readonly chooser = viewChild.required('chooser', { read: ElementRef<HTMLElement> });

  /**
   * Le bouton « Retirer la sauvegarde » disparaît avec la sauvegarde : le focus clavier revient à « Choisir une
   * sauvegarde », sinon il retombe sur la page.
   */
  protected clear(): void {
    this.cleared.emit();
    afterNextRender(() => this.chooser().nativeElement.focus(), { injector: this.injector });
  }

  protected readonly busy = computed(() => this.phase() === 'reading' || this.phase() === 'computing');
  protected readonly settled = computed(() => this.phase() === 'ready' || this.phase() === 'error');

  protected readonly status = computed(() => {
    const text = PHASE_TEXT[this.phase()];
    const fileName = this.fileName();
    return fileName && this.phase() !== 'idle' ? `${fileName} · ${text}` : text;
  });

  protected pick(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    // Vidé pour qu'un même fichier rechoisi (une sauvegarde plus récente du même nom) relance bien la lecture.
    input.value = '';
    if (file) {
      this.chosen.emit(file);
    }
  }

  protected dragOver(event: DragEvent): void {
    // Sans cela, le navigateur refuse le dépôt et ouvre le fichier dans l'onglet.
    event.preventDefault();
    this.dragging.set(true);
  }

  protected dragLeave(event: DragEvent): void {
    // Survoler un enfant de la zone déclenche aussi dragleave : on ne désactive que si l'on sort vraiment.
    const zone = event.currentTarget as HTMLElement;
    if (!(event.relatedTarget instanceof Node) || !zone.contains(event.relatedTarget)) {
      this.dragging.set(false);
    }
  }

  protected drop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    const file = event.dataTransfer?.files[0];
    if (file) {
      this.chosen.emit(file);
    }
  }
}
