import { Component, computed, inject } from '@angular/core';

import { CatalogState } from '../../shared/catalog/catalog-state';
import { ProblemBanner } from '../../shared/problem-banner/problem-banner';
import { SaveState } from '../../shared/savegame/save-state';
import { BalanceTable } from '../balance-table/balance-table';
import { IgnoredSummary } from '../ignored-summary/ignored-summary';
import { type ItemInfos, itemInfos } from '../item-infos';
import { PowerSummary } from '../power-summary/power-summary';
import { SaveDrop } from '../save-drop/save-drop';
import { UnderusedList } from '../underused-list/underused-list';

/**
 * Écran « Mon usine » (D-120) : dépôt d'une sauvegarde, puis les trois blocs du rapport d'usine (D-115) : bilan par
 * item, machines sous-utilisées, électricité. L'état (fichier, phase, relevé, rapport) est celui de `SaveState`, partagé
 * avec le planificateur ; le fichier ne quitte pas le navigateur, seul le relevé part au serveur (D-114).
 */
@Component({
  selector: 'app-factory-page',
  imports: [BalanceTable, IgnoredSummary, PowerSummary, ProblemBanner, SaveDrop, UnderusedList],
  templateUrl: './factory-page.html',
  styleUrl: './factory-page.scss',
})
export class FactoryPage {
  protected readonly save = inject(SaveState);
  private readonly catalog = inject(CatalogState);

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
