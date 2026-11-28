import type { ItemDto, PowerDto } from '../../api/generated';

/** Forme physique d'un item : elle fixe l'unité de ses débits. */
export type ItemForm = ItemDto['form'];

const twoDecimals = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });
const oneDecimal = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 });

/** Nombre en fr-FR, au plus deux décimales, sans zéros inutiles : 2,67 ; 120 ; 0,5. */
export function formatNumber(value: number): string {
  return twoDecimals.format(value);
}

/** Unité d'un débit : « /min » (pièces) pour un solide, « m³/min » pour un fluide. */
export function rateUnit(form: ItemForm): string {
  return form === 'SOLID' ? '/min' : 'm³/min';
}

/** Débit avec son unité : pièces/min pour un solide, m³/min pour un fluide. */
export function formatRate(ratePerMinute: number, form: ItemForm): string {
  return `${formatNumber(ratePerMinute)} ${rateUnit(form)}`;
}

/**
 * Puissance : « ≈ 438 MW » si elle est fixe, « 400 – 520 MW » pour une machine à puissance variable. Les lignes du
 * tableau omettent le « ≈ » (`approximate = false`), comme la maquette ; les totaux le gardent.
 */
export function formatPower(power: PowerDto, approximate = true): string {
  if (power.min !== power.max) {
    return `${formatNumber(power.min)} – ${formatNumber(power.max)} MW`;
  }
  return `${approximate ? '≈ ' : ''}${formatNumber(power.min)} MW`;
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

const significant = new Intl.NumberFormat('fr-FR', { maximumSignificantDigits: 2 });

/**
 * Quantité qui ne doit pas s'afficher 0 si elle ne l'est pas (D-82) : deux décimales au plus, comme
 * {@link formatNumber} ; sous 0,01, deux chiffres significatifs (0,0034).
 */
export function formatQuantity(value: number): string {
  return value > 0 && value < 0.01 ? significant.format(value) : formatNumber(value);
}

/**
 * Objectif du titre du plan (D-35) : « 5 Ordinateur(s) /min », « 240 m³/min Pétrole brut » ; un très petit débit
 * garde deux chiffres significatifs (D-82). Le nom s'accorde au débit affiché : 1,996 s'écrit « 2 Ordinateur(s) ».
 */
export function planTitle(item: ItemDto, ratePerMinute: number): string {
  const rate = formatQuantity(ratePerMinute);
  return item.form === 'SOLID'
    ? `${rate} ${pluralLabel(item.name, Math.round(ratePerMinute * 100) / 100, item.form)} /min`
    : `${rate} ${rateUnit(item.form)} ${item.name}`;
}
