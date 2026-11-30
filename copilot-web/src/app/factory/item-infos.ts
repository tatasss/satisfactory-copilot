import type { ItemDto } from '../api/generated';
import { type ItemForm, formatQuantity, itemLabels, rateUnit } from '../shared/format/format';

/** Ce que le rapport d'usine doit savoir d'un item, qu'il ne donne qu'en id : son nom et sa forme (unité du débit). */
export interface ItemInfo {
  readonly name: string;
  readonly form: ItemForm;
}

/** Les items du catalogue par id. */
export type ItemInfos = ReadonlyMap<string, ItemInfo>;

/** Index du catalogue par id ; le nom suit la règle de D-110 (forme ajoutée quand deux items portent le même nom). */
export function itemInfos(items: readonly ItemDto[]): ItemInfos {
  const labels = itemLabels(items);
  return new Map(items.map(item => [item.id, { name: labels.get(item.id) ?? item.name, form: item.form }]));
}

/** Nom de l'item, ou son id tant que le catalogue ne le connaît pas. */
export function itemName(infos: ItemInfos, itemId: string): string {
  return infos.get(itemId)?.name ?? itemId;
}

/** Débit par minute dans l'unité de la forme de l'item (« /min » par défaut), jamais arrondi à zéro (D-82). */
export function itemRate(infos: ItemInfos, itemId: string, ratePerMinute: number): string {
  return `${formatQuantity(ratePerMinute)} ${rateUnit(infos.get(itemId)?.form ?? 'SOLID')}`;
}
