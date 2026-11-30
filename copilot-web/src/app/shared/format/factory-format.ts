import type { SnapshotPositionDto } from '../../api/generated';
import { formatNumber, formatPercent } from './format';

// Signe moins typographique (U+2212), plus lisible que le trait d'union que fr-FR écrit pour un négatif.
const MINUS = '−';

const meters = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });

/** Un mètre arrondi, avec un vrai signe moins ; jamais « −0 ». */
function formatMeters(centimeters: number): string {
  const rounded = Math.round(centimeters / 100);
  return `${rounded < 0 ? MINUS : ''}${meters.format(Math.abs(rounded))} m`;
}

/** Position de la carte, lue en centimètres dans la sauvegarde, écrite en mètres : « x 1 234 m · y −3 456 m · z 12 m ». */
export function formatPosition(position: SnapshotPositionDto): string {
  return `x ${formatMeters(position.x)} · y ${formatMeters(position.y)} · z ${formatMeters(position.z)}`;
}

/** Un nombre déjà écrit : « -0 » (zéro négatif, ou négatif arrondi à zéro) s'écrit « 0 ». */
const withoutNegativeZero = (text: string) => (/^[-−]0(?:[^\d,]|$)/.test(text) ? text.slice(1) : text);

/** Rapport en pourcentage (1 = 100 %), une décimale au plus : productivité et horloge du relevé. */
export function formatRatio(ratio: number): string {
  return withoutNegativeZero(formatPercent(ratio * 100));
}

/** Puissance en MW, au plus deux décimales : « 840 MW ». */
export function formatMegawatts(megawatts: number): string {
  return withoutNegativeZero(`${formatNumber(megawatts)} MW`);
}

/** Nombre signé : « +12 », « −12,5 », « 0 » (un nombre qui s'arrondit à zéro n'a pas de signe). */
export function formatSigned(value: number): string {
  const magnitude = formatNumber(Math.abs(value));
  return magnitude === '0' ? magnitude : `${value < 0 ? MINUS : '+'}${magnitude}`;
}

/** Écart de puissance signé : « +230 MW », « −50 MW ». */
export function formatSignedMegawatts(megawatts: number): string {
  return `${formatSigned(megawatts)} MW`;
}
