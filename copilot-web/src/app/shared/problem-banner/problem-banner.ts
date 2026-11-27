import { Component, input, output } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';

/**
 * Bandeau d'erreur ou d'avertissement (D-36). Le contenu projeté complète le message (goulots, objectifs
 * inatteignables…) ; le bouton « Réessayer » n'apparaît que si `retryable` est vrai.
 */
@Component({
  selector: 'app-problem-banner',
  imports: [MatButton, MatIcon],
  templateUrl: './problem-banner.html',
  styleUrl: './problem-banner.scss',
  host: {
    role: 'alert',
    '[class.warning]': "tone() === 'warning'",
  },
})
export class ProblemBanner {
  readonly tone = input<'error' | 'warning'>('error');
  readonly message = input.required<string>();
  readonly retryable = input(false);
  readonly retry = output<void>();
}
