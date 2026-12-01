import { NgTemplateOutlet } from '@angular/common';
import { Component, DestroyRef, computed, inject, linkedSignal } from '@angular/core';
import {
  MatAccordion,
  MatExpansionPanel,
  MatExpansionPanelDescription,
  MatExpansionPanelHeader,
  MatExpansionPanelTitle,
} from '@angular/material/expansion';

import type { FactoryReportDto } from '../../api/generated';
import { CatalogState } from '../../shared/catalog/catalog-state';
import {
  formatBalanceSummary,
  formatMachinesSummary,
  formatPowerSummary,
  type SummaryPart,
  summaryTitle,
} from '../../shared/format/factory-format';
import { ProblemBanner } from '../../shared/problem-banner/problem-banner';
import { type SavePhase, SaveState } from '../../shared/savegame/save-state';
import { AssistantPanel } from '../assistant-panel/assistant-panel';
import { AssistantState } from '../assistant/assistant-state';
import { BalanceTable } from '../balance-table/balance-table';
import { IgnoredSummary } from '../ignored-summary/ignored-summary';
import { type ItemInfos, itemInfos, itemName, itemRate } from '../item-infos';
import { PowerSummary } from '../power-summary/power-summary';
import { SaveDrop } from '../save-drop/save-drop';
import { UnderusedList } from '../underused-list/underused-list';

/** Les quatre sections de l'accordéon. */
type Section = 'assistant' | 'balance' | 'underused' | 'power';

/** Résumé d'un en-tête : ses éléments, et leur texte complet pour l'infobulle quand l'en-tête les tronque. */
interface Summary {
  readonly parts: readonly SummaryPart[];
  readonly title: string;
}

const summary = (parts: readonly SummaryPart[]): Summary => ({ parts, title: summaryTitle(parts) });

/**
 * Écran « Mon usine » (D-120) : dépôt d'une sauvegarde, puis l'assistant (D-126) et les trois blocs du rapport d'usine
 * (D-115) : bilan par item, machines sous-utilisées, électricité. L'état (fichier, phase, relevé, rapport) est celui de `SaveState`, partagé
 * avec le planificateur ; le fichier ne quitte pas le navigateur, seul le relevé part au serveur (D-114).
 *
 * Les blocs forment un accordéon : une seule section ouverte à la fois (aucune à l'arrivée d'un rapport, D-126), qui prend
 * toute la hauteur laissée sous la barre de dépôt ; les en-têtes repliés restent visibles et résument leur section.
 * Quand la barre de dépôt est compacte, une sauvegarde lâchée n'importe où sur la page est lue.
 */
@Component({
  selector: 'app-factory-page',
  host: { '(dragover)': 'dragOver($event)', '(drop)': 'drop($event)' },
  imports: [
    AssistantPanel,
    BalanceTable,
    IgnoredSummary,
    MatAccordion,
    MatExpansionPanel,
    MatExpansionPanelDescription,
    MatExpansionPanelHeader,
    MatExpansionPanelTitle,
    NgTemplateOutlet,
    PowerSummary,
    ProblemBanner,
    SaveDrop,
    UnderusedList,
  ],
  templateUrl: './factory-page.html',
  styleUrl: './factory-page.scss',
})
export class FactoryPage {
  protected readonly save = inject(SaveState);
  protected readonly assistant = inject(AssistantState);
  private readonly catalog = inject(CatalogState);

  constructor() {
    // Le service est à la racine : la conversation survit à la page, mais une réponse en cours s'arrête quand on la quitte,
    // et le statut est relu à chaque arrivée (une clé a pu être ajoutée entre-temps).
    this.assistant.reloadStatus();
    inject(DestroyRef).onDestroy(() => this.assistant.stop());
  }

  /**
   * Barre de dépôt sur une ligne : une fois la sauvegarde lue, et pendant la relecture d'une sauvegarde déjà affichée
   * (la page ne saute pas) ; une première lecture, ou une lecture qui suit une erreur, garde la grande zone.
   */
  protected readonly compact = linkedSignal<SavePhase, boolean>({
    source: this.save.phase,
    computation: (phase, previous) =>
      phase === 'ready' || ((phase === 'reading' || phase === 'computing') && previous?.value === true),
  });

  /** Noms et formes des items, tant que le catalogue est là ; sans lui, les ids s'affichent à la place des noms. */
  protected readonly items = computed<ItemInfos>(() =>
    itemInfos(this.catalog.items.hasValue() ? this.catalog.items.value() : []),
  );

  /** Rapport affiché : seulement une fois prêt, jamais celui d'une sauvegarde que l'on est en train de remplacer. */
  protected readonly report = computed(() => (this.save.phase() === 'ready' ? this.save.report() : undefined));

  /** Section ouverte (aucune si l'on a tout refermé) : aucune à l'arrivée de chaque rapport (D-126). */
  protected readonly open = linkedSignal<FactoryReportDto | undefined, Section | null>({
    source: this.report,
    computation: () => null,
  });

  /** Résumé du bilan, montré sur son en-tête replié. */
  protected readonly balanceSummary = computed(() => {
    const report = this.report();
    return summary(report ? formatBalanceSummary(report.balance) : []);
  });

  /** Résumé des machines sous-utilisées, montré sur leur en-tête replié. */
  protected readonly underusedSummary = computed(() => {
    const report = this.report();
    const items = this.items();
    return summary(
      report
        ? formatMachinesSummary(report.underused, (itemId, perMinute) => ({
            rate: itemRate(items, itemId, perMinute),
            itemName: itemName(items, itemId),
          }))
        : [],
    );
  });

  /** Résumé de l'électricité, montré sur son en-tête replié. */
  protected readonly powerSummary = computed(() => {
    const report = this.report();
    return summary(report ? formatPowerSummary(report.power) : []);
  });

  /**
   * Un panneau s'ouvre ou se referme. L'accordéon referme lui-même le précédent quand on en ouvre un autre : sa
   * fermeture n'efface la section ouverte que si c'est encore la sienne, quel que soit l'ordre des deux événements.
   */
  protected toggled(section: Section, expanded: boolean): void {
    if (expanded) {
      this.open.set(section);
    } else if (this.open() === section) {
      this.open.set(null);
    }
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
