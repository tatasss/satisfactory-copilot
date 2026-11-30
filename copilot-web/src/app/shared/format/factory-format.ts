import type {
  FactoryItemBalanceDto,
  FactoryPowerDto,
  FactoryUnderusedGroupDto,
  SnapshotPositionDto,
} from '../../api/generated';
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

/** Item qui se vide : net négatif une fois arrondi comme à l'affichage, et production connue (D-117). */
export function isDeficit(line: FactoryItemBalanceDto): boolean {
  return !line.productionUnknown && formatSigned(line.netPerMinute).startsWith(MINUS);
}

/** Morceau d'un résumé : `mono` pour un nombre (police à chasse fixe), le reste est du texte courant. */
export interface SummarySegment {
  readonly text: string;
  readonly mono: boolean;
}

/** Un élément du résumé d'un en-tête ; `negative` l'écrit en couleur d'erreur (le signe moins porte déjà le sens). */
export interface SummaryPart {
  readonly segments: readonly SummarySegment[];
  readonly negative: boolean;
}

const text = (value: string): SummarySegment => ({ text: value, mono: false });
const number = (value: string): SummarySegment => ({ text: value, mono: true });
const part = (negative: boolean, ...segments: SummarySegment[]): SummaryPart => ({ segments, negative });

/** Texte complet d'un résumé, pour l'infobulle quand l'en-tête le tronque. */
export function summaryTitle(parts: readonly SummaryPart[]): string {
  return parts.map(item => item.segments.map(segment => segment.text).join('')).join(' · ');
}

/** Résumé du bilan : « 2 items en déficit » (ou « Aucun item en déficit »), puis « 1 en production inconnue » s'il y en a. */
export function formatBalanceSummary(balance: readonly FactoryItemBalanceDto[]): SummaryPart[] {
  const deficits = balance.filter(isDeficit).length;
  const unknown = balance.filter(line => line.productionUnknown).length;
  const parts = [
    deficits === 0
      ? part(false, text('Aucun item en déficit'))
      : part(false, number(formatNumber(deficits)), text(` ${deficits > 1 ? 'items' : 'item'} en déficit`)),
  ];
  if (unknown > 0) {
    parts.push(part(false, number(formatNumber(unknown)), text(' en production inconnue')));
  }
  return parts;
}

/** « de Plastique », mais « d'Eau » : l'élision devant une voyelle ou un h. */
const withDe = (name: string) => (/^[aeiouyhàâäéèêëîïôöùûü]/i.test(name) ? `d’${name}` : `de ${name}`);

/** Perte d'un item : « −540 m³/min d'Eau » (le débit arrive déjà écrit, avec son unité). */
export function formatLoss(rate: string, itemName: string): string {
  return `−${rate} ${withDe(itemName)}`;
}

/**
 * Résumé des machines sous-utilisées : leur nombre, puis la plus grosse perte (le groupe en tête du tri du serveur qui a
 * une perte lue, `loss` donne son débit déjà écrit et le nom de l'item) ; « Aucune machine arrêtée ou sous-utilisée »
 * quand il n'y a aucun groupe, comme le panneau.
 */
export function formatMachinesSummary(
  groups: readonly FactoryUnderusedGroupDto[],
  loss: (itemId: string, perMinute: number) => { rate: string; itemName: string },
): SummaryPart[] {
  if (groups.length === 0) {
    return [part(false, text('Aucune machine arrêtée ou sous-utilisée'))];
  }
  const machines = groups.reduce((total, group) => total + group.count, 0);
  const parts = [part(false, number(formatNumber(machines)), text(` ${machines > 1 ? 'machines' : 'machine'}`))];
  const biggest = groups.find(group => group.lostItemId !== null && group.lostPerMinute !== null);
  if (biggest?.lostItemId != null && biggest.lostPerMinute !== null) {
    const { rate, itemName } = loss(biggest.lostItemId, biggest.lostPerMinute);
    parts.push(part(false, text('plus grosse perte : '), number(`${MINUS}${rate}`), text(` ${withDe(itemName)}`)));
  }
  return parts;
}

/** Résumé de l'électricité : écart signé (en erreur s'il s'affiche négatif), puissance produite et consommée (moyenne). */
export function formatPowerSummary(power: FactoryPowerDto): SummaryPart[] {
  return [
    part(formatSigned(power.balanceMW).startsWith(MINUS), number(formatSignedMegawatts(power.balanceMW))),
    part(
      false,
      number(formatMegawatts(power.producedMW)),
      text(' produits / '),
      number(formatMegawatts(power.consumedAverageMW)),
      text(' consommés'),
    ),
  ];
}
