import type { ItemDto, PowerDto } from '../../api/generated';

/** Forme physique d'un item : elle fixe l'unité de ses débits. */
export type ItemForm = ItemDto['form'];

const twoDecimals = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });
const oneDecimal = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 });

/** Nombre en fr-FR, au plus deux décimales, sans zéros inutiles : 2,67 ; 120 ; 0,5. */
export function formatNumber(value: number): string {
  return twoDecimals.format(value);
}

/** Débit avec son unité : pièces/min pour un solide, m³/min pour un fluide. */
export function formatRate(ratePerMinute: number, form: ItemForm): string {
  return `${formatNumber(ratePerMinute)} ${form === 'SOLID' ? '/min' : 'm³/min'}`;
}

/** Puissance : « ≈ 438 MW » si elle est fixe, « 400 – 520 MW » pour une machine à puissance variable. */
export function formatPower(power: PowerDto): string {
  return power.min === power.max
    ? `≈ ${formatNumber(power.min)} MW`
    : `${formatNumber(power.min)} – ${formatNumber(power.max)} MW`;
}

/** Pourcentage avec une décimale au plus : 88,9 %. */
export function formatPercent(percent: number): string {
  return `${oneDecimal.format(percent)} %`;
}

/**
 * Nom d'item accordé au débit (D-35) : « (s) » en fin de nom pour un solide d'au moins 2 pièces/min. On n'accorde
 * pas le bon mot d'un nom composé (« Tôle de cuivre(s) »), limite acceptée.
 */
export function pluralLabel(name: string, ratePerMinute: number, form: ItemForm): string {
  return form === 'SOLID' && ratePerMinute >= 2 ? `${name}(s)` : name;
}

/** Objectif du titre du plan (D-35) : « 5 Ordinateur(s) /min », « 240 m³/min Pétrole brut ». */
export function planTitle(item: ItemDto, ratePerMinute: number): string {
  return item.form === 'SOLID'
    ? `${formatNumber(ratePerMinute)} ${pluralLabel(item.name, ratePerMinute, item.form)} /min`
    : `${formatRate(ratePerMinute, item.form)} ${item.name}`;
}
