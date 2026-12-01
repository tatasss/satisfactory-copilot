import { TextFieldModule } from '@angular/cdk/text-field';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  afterRenderEffect,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormField, disabled, form, maxLength } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatFormField, MatHint, MatLabel } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatOption, MatSelect } from '@angular/material/select';

import { UNAVAILABLE_DETAIL } from '../../api/problem';
import { MarkdownPipe } from '../../shared/markdown/markdown.pipe';
import { ProblemBanner } from '../../shared/problem-banner/problem-banner';
import { AssistantExchange, AssistantState } from '../assistant/assistant-state';
import { formatCostLine } from './cost-line';

/** Libellés français des niveaux d'effort du serveur ; un niveau inconnu s'affiche par son id. */
const EFFORT_LABELS: Readonly<Record<string, string>> = {
  low: 'Bas',
  medium: 'Moyen',
  high: 'Élevé',
  xhigh: 'Très élevé',
  max: 'Maximal',
};

/** Distance au bas du fil (px) en deçà de laquelle l'utilisateur est considéré comme « en bas » : le fil le suit. */
const PINNED_THRESHOLD = 40;

/**
 * Chat de l'assistant de « Mon usine » (D-126, D-132 à D-138), contenu du premier panneau de l'accordéon : barre
 * (modèle, effort, nouvelle conversation), fil des échanges, saisie. L'état est celui d'`AssistantState` ; le composant ne
 * fait que l'afficher et lui relayer les actions. Sans clé API ou si le statut est injoignable, il explique ou propose de
 * réessayer au lieu du chat.
 *
 * Le fil défile tout seul vers le bas pendant la réponse, sauf si l'utilisateur est remonté lire plus haut. Il n'est pas
 * une région vivante (`aria-live="off"`, malgré `role="log"`) : la réponse arrive par petits morceaux, un lecteur d'écran
 * relirait tout le flux à chaque morceau. Une région masquée annonce seulement la fin de la réponse.
 */
@Component({
  selector: 'app-assistant-panel',
  imports: [
    FormField,
    MarkdownPipe,
    MatButton,
    MatFormField,
    MatHint,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatProgressBar,
    MatSelect,
    ProblemBanner,
    TextFieldModule,
  ],
  templateUrl: './assistant-panel.html',
  styleUrl: './assistant-panel.scss',
})
export class AssistantPanel {
  protected readonly assistant = inject(AssistantState);
  private readonly injector = inject(Injector);

  protected readonly unavailableDetail = UNAVAILABLE_DETAIL;

  private readonly thread = viewChild<ElementRef<HTMLElement>>('thread');
  private readonly field = viewChild<ElementRef<HTMLTextAreaElement>>('field');
  /** Le fil est calé en bas : il suit la réponse. Faux dès que l'utilisateur est remonté. */
  private pinned = true;

  private readonly model = signal({ question: '' });
  protected readonly draft = form(this.model, path => {
    disabled(path.question, () => this.assistant.limitReached());
    maxLength(path.question, () => this.assistant.maxQuestionLength());
  });

  protected readonly length = computed(() => this.model().question.length);
  protected readonly empty = computed(() => this.model().question.trim() === '');

  /** Annonce vocale de la fin d'une réponse (région masquée) ; vide pendant la réponse. */
  protected readonly announcement = computed(() => {
    const last = this.assistant.exchanges().at(-1);
    // Un problème déjà affiché dans un bandeau role="alert" n'est pas relu ici (pas de double lecture).
    if (last?.problem && last.problem.kind !== 'refusal') {
      return '';
    }
    switch (last?.state) {
      case 'done':
        return last.problem?.message ?? (last.stop === 'MAX_TOKENS' ? 'Réponse coupée.' : 'Réponse terminée.');
      case 'interrupted':
        return 'Réponse interrompue.';
      case 'error':
        return last.problem?.message ?? '';
      default:
        return '';
    }
  });

  constructor() {
    // Après chaque rendu où le fil a changé (texte reçu, nouvelle question, ligne d'information), le recaler en bas s'il y était.
    afterRenderEffect(() => {
      this.assistant.exchanges();
      this.assistant.notice();
      const thread = this.thread()?.nativeElement;
      if (thread && this.pinned) {
        thread.scrollTop = thread.scrollHeight;
      }
    });
  }

  protected effortLabel(effort: string): string {
    return EFFORT_LABELS[effort] ?? effort;
  }

  /** Le fil a défilé : on le suit encore s'il est (presque) en bas, on le laisse tranquille si l'utilisateur est remonté. */
  protected scrolled(thread: HTMLElement): void {
    this.pinned = thread.scrollHeight - thread.scrollTop - thread.clientHeight <= PINNED_THRESHOLD;
  }

  /** Texte de la ligne d'état d'une réponse en cours : l'outil appelé, ou la réflexion tant que rien n'est arrivé. */
  protected progress(exchange: AssistantExchange): string | undefined {
    if (exchange.state !== 'streaming') {
      return undefined;
    }
    return exchange.toolLabel ?? (exchange.answer === '' ? 'Réflexion…' : undefined);
  }

  protected costUnknown(exchange: AssistantExchange): boolean {
    return exchange.state === 'interrupted' && !exchange.usage;
  }

  protected cost(exchange: AssistantExchange): string {
    if (this.costUnknown(exchange)) {
      return 'coût inconnu (réponse arrêtée)';
    }
    return formatCostLine({
      modelName: exchange.model ? this.assistant.modelName(exchange.model) : undefined,
      toolCalls: exchange.toolCalls,
      usage: exchange.usage,
    });
  }

  /** Entrée envoie ; Maj+Entrée va à la ligne ; une validation de composition (IME) n'envoie rien. */
  protected enter(event: Event): void {
    // `(keydown.enter)` ne se déclenche pas avec Maj : seule la composition (IME, keyCode 229) reste à écarter.
    if (!(event instanceof KeyboardEvent) || event.isComposing || event.keyCode === 229) {
      return;
    }
    event.preventDefault();
    this.send();
  }

  /** Envoie la question ; la saisie n'est vidée que si l'état l'a acceptée (sinon on ne perd pas ce qui a été écrit). */
  protected send(): void {
    if (this.assistant.ask(this.model().question)) {
      this.pinned = true;
      // reset() réécrit aussi le contrôle natif et sa mémoire de dernière valeur écrite, ce que model.set() laisse à un rendu.
      this.draft().reset({ question: '' });
      this.focusField();
    }
  }

  protected stop(): void {
    this.assistant.stop();
    this.focusField();
  }

  protected retry(): void {
    this.pinned = true;
    this.assistant.retry();
  }

  protected newConversation(): void {
    this.pinned = true;
    this.assistant.reset();
    this.focusField();
  }

  /** Le focus revient dans la saisie une fois le rendu fini (elle peut être réactivée par ce même rendu). */
  private focusField(): void {
    afterNextRender(() => this.field()?.nativeElement.focus(), { injector: this.injector });
  }
}
