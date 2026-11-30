import { ApplicationRef, Component, DestroyRef, computed, inject, input, viewChildren } from '@angular/core';
import {
  MatAccordion,
  MatExpansionPanel,
  MatExpansionPanelContent,
  MatExpansionPanelDescription,
  MatExpansionPanelHeader,
  MatExpansionPanelTitle,
} from '@angular/material/expansion';

import type {
  FactoryExtractorGroupDto,
  FactoryIdCountDto,
  FactoryUnderusedGroupDto,
  FactoryUnderusedMachineDto,
  FactoryUnmeasuredDto,
} from '../../api/generated';
import { formatLoss, formatPosition, formatRatio } from '../../shared/format/factory-format';
import { type ItemInfos, itemName, itemRate } from '../item-infos';

interface MachineRow {
  readonly productivity: string;
  readonly clock: string;
  readonly cause: string;
  readonly position: string;
}

interface GroupView {
  readonly key: string;
  readonly count: string;
  readonly title: string;
  readonly loss: string;
  readonly machines: readonly MachineRow[];
}

/** Production perdue d'un extracteur hors eau : sa production n'est pas lue (D-117), donc la perte non plus. */
const LOSS_UNKNOWN = 'production non lue';

/** Nom d'une machine, ou son id signalé absent des données du jeu. */
const missing = (id: string, name: string | null) => name ?? `${id} (absent des données du jeu)`;

/** « 3 × Constructeur » : le nombre de machines et leur nom, ou leur id si le catalogue ne les connaît pas. */
const counted = (entry: FactoryIdCountDto) => `${entry.count} × ${entry.name ?? entry.id}`;

/**
 * Bloc 2 de « Mon usine » : machines arrêtées ou sous-utilisées (D-115, D-123). En tête, les extracteurs ; puis un
 * panneau par groupe (recette, ou extracteur et ressource), dont les machines ne sont rendues qu'une fois le panneau
 * déplié ; sous le bloc, en une ligne chacune, les machines non mesurées et celles sans recette.
 */
@Component({
  selector: 'app-underused-list',
  imports: [
    MatAccordion,
    MatExpansionPanel,
    MatExpansionPanelContent,
    MatExpansionPanelDescription,
    MatExpansionPanelHeader,
    MatExpansionPanelTitle,
  ],
  templateUrl: './underused-list.html',
  styleUrl: './underused-list.scss',
})
export class UnderusedList {
  readonly groups = input.required<readonly FactoryUnderusedGroupDto[]>();
  readonly extractors = input.required<readonly FactoryExtractorGroupDto[]>();
  readonly unmeasured = input.required<FactoryUnmeasuredDto>();
  /** Machines de production construites sans recette, par machine (`ignored.noRecipe`). */
  readonly noRecipe = input.required<readonly FactoryIdCountDto[]>();
  readonly items = input.required<ItemInfos>();

  protected readonly extractorLines = computed(() => {
    const items = this.items();
    return this.extractors().map(group => {
      const resource = group.resourceItemId ? ` — ${itemName(items, group.resourceItemId)}` : '';
      const underused =
        group.underusedCount > 0
          ? `, dont ${group.underusedCount} ${group.underusedCount > 1 ? 'sous-utilisées' : 'sous-utilisée'}`
          : '';
      return {
        key: `${group.machineId}|${group.resourceItemId ?? ''}`,
        text: `${group.count} × ${missing(group.machineId, group.machineName)}${resource}${underused}`,
      };
    });
  });

  /** Les groupes d'extracteurs d'abord (D-115), puis ceux de recettes, chacun dans l'ordre du serveur (perte décroissante). */
  protected readonly groupViews = computed<GroupView[]>(() => {
    const items = this.items();
    const views = this.groups().map(group => {
      const machine = missing(group.machineId, group.machineName);
      const subject =
        group.recipeId === null
          ? group.resourceItemId === null
            ? ''
            : itemName(items, group.resourceItemId)
          : (group.recipeName ?? group.recipeId);
      return {
        extractor: group.recipeId === null,
        view: {
          key: `${group.machineId}|${group.recipeId ?? ''}|${group.resourceItemId ?? ''}`,
          count: `${group.count} ×`,
          title: `${machine}${subject ? ` — ${subject}` : ''}`,
          loss:
            group.lostPerMinute === null || group.lostItemId === null
              ? LOSS_UNKNOWN
              : formatLoss(itemRate(items, group.lostItemId, group.lostPerMinute), itemName(items, group.lostItemId)),
          machines: group.machines.map(row => this.machineRow(row)),
        } satisfies GroupView,
      };
    });
    return [...views.filter(entry => entry.extractor), ...views.filter(entry => !entry.extractor)].map(entry => entry.view);
  });

  private readonly panels = viewChildren(MatExpansionPanel);
  private readonly application = inject(ApplicationRef);

  /** Panneaux de groupe que l'impression a ouverts, à refermer ensuite ; vide hors impression. */
  private openedForPrint: MatExpansionPanel[] = [];

  constructor() {
    const destroyRef = inject(DestroyRef);
    window.addEventListener('beforeprint', this.beforePrint);
    window.addEventListener('afterprint', this.afterPrint);
    destroyRef.onDestroy(() => {
      window.removeEventListener('beforeprint', this.beforePrint);
      window.removeEventListener('afterprint', this.afterPrint);
    });
  }

  /**
   * Impression : les machines d'un groupe ne sont rendues qu'une fois son panneau déplié (`matExpansionPanelContent`) ;
   * on déplie donc tous les groupes avant d'imprimer, rendu forcé tout de suite car l'impression n'attend pas.
   */
  private readonly beforePrint = (): void => {
    this.openedForPrint = this.panels().filter(panel => !panel.expanded);
    for (const panel of this.openedForPrint) {
      panel.open();
    }
    this.application.tick();
  };

  private readonly afterPrint = (): void => {
    for (const panel of this.openedForPrint) {
      panel.close();
    }
    this.openedForPrint = [];
  };

  protected readonly unmeasuredLine = computed(() => {
    const { recipes, machines } = this.unmeasured();
    return [...recipes, ...machines].map(counted).join(', ');
  });

  protected readonly noRecipeLine = computed(() => this.noRecipe().map(counted).join(', '));

  private machineRow(machine: FactoryUnderusedMachineDto): MachineRow {
    return {
      productivity: formatRatio(machine.productivity),
      clock: formatRatio(machine.clock),
      cause: this.causeLabel(machine),
      position: formatPosition(machine.position),
    };
  }

  /** Cause par élimination (D-123) : une entrée sous la quantité d'un cycle, sinon la sortie ne part pas. */
  private causeLabel(machine: FactoryUnderusedMachineDto): string {
    switch (machine.cause) {
      case 'INPUT_MISSING':
        return machine.causeItemId ? `En manque d’entrée : ${itemName(this.items(), machine.causeItemId)}` : 'En manque d’entrée';
      case 'OUTPUT_BLOCKED':
        return 'Sortie bloquée';
      default:
        // Un extracteur à la sortie vide n'a aucune cause lisible (D-123).
        return 'Aucune cause lisible';
    }
  }
}
