import { Component, computed, input } from '@angular/core';
import { MatTableModule } from '@angular/material/table';

import type { FactoryItemBalanceDto } from '../../api/generated';
import { formatSigned } from '../../shared/format/factory-format';
import { rateUnit } from '../../shared/format/format';
import { type ItemInfos, itemName, itemRate } from '../item-infos';

const MINUS_SIGN = '−';

interface BalanceRow {
  readonly id: string;
  readonly name: string;
  readonly produced: string;
  readonly consumed: string;
  readonly net: string;
  /** Net négatif d'un item dont la production est connue : l'item se vide. */
  readonly negative: boolean;
  readonly unknown: boolean;
}

/** Texte de la production d'une ressource extraite : sa pureté n'est pas dans la sauvegarde (D-117). */
const UNKNOWN_PRODUCTION = 'inconnue';

/**
 * Bloc 1 de « Mon usine » : bilan par item au débit réel, dans l'ordre du serveur (les items qui se vident en tête,
 * D-115). Un extracteur hors eau n'a pas de production lue : « inconnue », et le net n'est qu'un minimum.
 */
@Component({
  selector: 'app-balance-table',
  imports: [MatTableModule],
  templateUrl: './balance-table.html',
  styleUrl: './balance-table.scss',
})
export class BalanceTable {
  readonly balance = input.required<readonly FactoryItemBalanceDto[]>();
  readonly items = input.required<ItemInfos>();

  protected readonly columns = ['item', 'produced', 'consumed', 'net'];

  protected readonly rows = computed<BalanceRow[]>(() => {
    const items = this.items();
    return this.balance().map(line => {
      // Le net signé garde l'unité de l'item : « −2,5 /min », « +5 m³/min ».
      const signedNet = `${formatSigned(line.netPerMinute)} ${rateUnit(items.get(line.itemId)?.form ?? 'SOLID')}`;
      return {
        id: line.itemId,
        name: itemName(items, line.itemId),
        produced: line.productionUnknown ? UNKNOWN_PRODUCTION : itemRate(items, line.itemId, line.producedPerMinute),
        consumed: itemRate(items, line.itemId, line.consumedPerMinute),
        net: line.productionUnknown ? `≥ ${signedNet}` : signedNet,
        negative: formatSigned(line.netPerMinute).startsWith(MINUS_SIGN) && !line.productionUnknown,
        unknown: line.productionUnknown,
      };
    });
  });

  protected readonly hasUnknown = computed(() => this.rows().some(row => row.unknown));
}
