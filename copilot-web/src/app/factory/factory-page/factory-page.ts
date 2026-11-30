import {
  Component,
  ElementRef,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';

import { CatalogState } from '../../shared/catalog/catalog-state';
import { ProblemBanner } from '../../shared/problem-banner/problem-banner';
import { type SavePhase, SaveState } from '../../shared/savegame/save-state';
import { BalanceTable } from '../balance-table/balance-table';
import { IgnoredSummary } from '../ignored-summary/ignored-summary';
import { type ItemInfos, itemInfos } from '../item-infos';
import { PowerSummary } from '../power-summary/power-summary';
import { SaveDrop } from '../save-drop/save-drop';
import { UnderusedList } from '../underused-list/underused-list';

/** Les trois sections, dans l'ordre de l'écran : l'id de leur titre et le nom du point du sommaire. */
const SECTIONS = [
  { id: 'balance-title', label: 'Bilan par item' },
  { id: 'underused-title', label: 'Machines arrêtées ou sous-utilisées' },
  { id: 'power-title', label: 'Électricité' },
] as const;

/**
 * Écran « Mon usine » (D-120) : dépôt d'une sauvegarde, puis les trois blocs du rapport d'usine (D-115) : bilan par
 * item, machines sous-utilisées, électricité. L'état (fichier, phase, relevé, rapport) est celui de `SaveState`, partagé
 * avec le planificateur ; le fichier ne quitte pas le navigateur, seul le relevé part au serveur (D-114).
 *
 * Chaque bloc occupe un écran de la zone de défilement, sous la barre de dépôt qui reste en haut ; un sommaire de trois
 * points dit où l'on est (`IntersectionObserver`, ou le bas de la zone pour la dernière section) et saute d'un bloc à
 * l'autre. Quand la barre de dépôt est compacte, une sauvegarde lâchée n'importe où sur la page est lue.
 */
@Component({
  selector: 'app-factory-page',
  host: { '(dragover)': 'dragOver($event)', '(drop)': 'drop($event)' },
  imports: [BalanceTable, IgnoredSummary, PowerSummary, ProblemBanner, SaveDrop, UnderusedList],
  templateUrl: './factory-page.html',
  styleUrl: './factory-page.scss',
})
export class FactoryPage {
  protected readonly save = inject(SaveState);
  private readonly catalog = inject(CatalogState);

  protected readonly targets = SECTIONS;

  /**
   * Barre de dépôt sur une ligne : une fois la sauvegarde lue, et pendant la relecture d'une sauvegarde déjà affichée
   * (la page ne saute pas) ; une première lecture, ou une lecture qui suit une erreur, garde la grande zone.
   */
  protected readonly compact = linkedSignal<SavePhase, boolean>({
    source: this.save.phase,
    computation: (phase, previous) =>
      phase === 'ready' || ((phase === 'reading' || phase === 'computing') && previous?.value === true),
  });

  /** Titre de la section que l'on lit ; la première tant que rien d'autre n'a été observé. */
  protected readonly active = signal<string>(SECTIONS[0].id);

  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');
  private readonly sections = viewChildren<ElementRef<HTMLElement>>('section');

  constructor() {
    effect(onCleanup => {
      const root = this.scroller()?.nativeElement;
      const sections = this.sections();
      // Sans IntersectionObserver (jsdom), le point actif ne change qu'au clic.
      if (!root || sections.length === 0 || typeof IntersectionObserver === 'undefined') {
        return;
      }
      // Bande d'un pour cent au milieu de la zone : la section qui la croise est celle que l'on lit, même quand elle
      // est plus haute que l'écran.
      const observer = new IntersectionObserver(
        entries => {
          for (const entry of entries) {
            const id = entry.target.getAttribute('aria-labelledby');
            if (entry.isIntersecting && id) {
              this.active.set(id);
            }
          }
        },
        { root, rootMargin: '-49% 0px -50% 0px' },
      );
      for (const section of sections) {
        observer.observe(section.nativeElement);
      }
      onCleanup(() => observer.disconnect());
    });
  }

  /**
   * Fait défiler jusqu'à la section sans toucher à l'adresse de la page (sans animation si l'utilisateur la refuse),
   * puis met le focus sur son titre pour que le clavier et les lecteurs d'écran la suivent.
   */
  protected goTo(id: string): void {
    const section = this.sections().find(element => element.nativeElement.getAttribute('aria-labelledby') === id);
    if (!section) {
      return;
    }
    const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
    section.nativeElement.scrollIntoView({ behavior: reduced ? 'instant' : 'smooth', block: 'start' });
    section.nativeElement.querySelector<HTMLElement>('h2')?.focus({ preventScroll: true });
    this.active.set(id);
  }

  private atBottom = false;

  /**
   * Tout en bas de la zone, la dernière section est la courante même si le milieu de la zone n'y arrive jamais (elle
   * peut être plus courte qu'un écran). En quittant le bas, on reprend la section qui croise le milieu.
   */
  protected scrolled(): void {
    const root = this.scroller()?.nativeElement;
    if (!root) {
      return;
    }
    const bottom = root.scrollTop + root.clientHeight >= root.scrollHeight - 1;
    if (bottom) {
      this.active.set(SECTIONS[SECTIONS.length - 1].id);
    } else if (this.atBottom) {
      const { top, height } = root.getBoundingClientRect();
      const middle = top + height / 2;
      const current = this.sections().find(section => {
        const rect = section.nativeElement.getBoundingClientRect();
        return rect.top <= middle && middle < rect.bottom;
      });
      const id = current?.nativeElement.getAttribute('aria-labelledby');
      if (id) {
        this.active.set(id);
      }
    }
    this.atBottom = bottom;
  }

  /** Un fichier survole la page : accepté (au lieu d'être ouvert par le navigateur) seulement si la barre est compacte. */
  protected dragOver(event: DragEvent): void {
    if (this.compact() && event.dataTransfer?.types.includes('Files')) {
      event.preventDefault();
    }
  }

  /** Une sauvegarde lâchée hors de la barre de dépôt (qui traite le sien) est lue comme si on l'y avait déposée. */
  protected drop(event: DragEvent): void {
    const file = event.dataTransfer?.files[0];
    if (this.compact() && file && !event.defaultPrevented) {
      event.preventDefault();
      this.save.read(file);
    }
  }

  /** Noms et formes des items, tant que le catalogue est là ; sans lui, les ids s'affichent à la place des noms. */
  protected readonly items = computed<ItemInfos>(() =>
    itemInfos(this.catalog.items.hasValue() ? this.catalog.items.value() : []),
  );

  /** Rapport affiché : seulement une fois prêt, jamais celui d'une sauvegarde que l'on est en train de remplacer. */
  protected readonly report = computed(() => (this.save.phase() === 'ready' ? this.save.report() : undefined));

  /** Message du bandeau : celui de la lecture tel quel, ou le `detail` du serveur, déjà en français (D-36). */
  protected readonly problemMessage = computed(() => {
    const problem = this.save.problem();
    if (!problem) {
      return undefined;
    }
    return problem.kind === 'read' ? problem.message : problem.problem.detail;
  });

  /** Seul un serveur injoignable se réessaie : le fichier se redépose, `SaveState` n'a rien à relancer. */
  protected readonly serverDown = computed(() => {
    const problem = this.save.problem();
    return problem?.kind === 'api' && problem.problem.kind === 'unavailable';
  });
}
