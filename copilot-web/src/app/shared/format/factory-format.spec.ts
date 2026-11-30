import type { FactoryItemBalanceDto, FactoryPowerDto, FactoryUnderusedGroupDto } from '../../api/generated';
import {
  formatBalanceSummary,
  formatLoss,
  formatMachinesSummary,
  formatMegawatts,
  formatPosition,
  formatPowerSummary,
  formatRatio,
  formatSigned,
  formatSignedMegawatts,
  isDeficit,
  summaryTitle,
  type SummaryPart,
} from './factory-format';

// Les espaces insécables de fr-FR (U+202F) sont normalisés pour la lisibilité des attentes.
const NO_BREAK_SPACES = new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g');
const plain = (text: string) => text.replace(NO_BREAK_SPACES, ' ');

describe('formatage du tableau de bord des usines', () => {
  it('écrit une position en centimètres en mètres, avec un vrai signe moins', () => {
    expect(plain(formatPosition({ x: 123_400, y: -345_600, z: 1_200 }))).toBe('x 1 234 m · y −3 456 m · z 12 m');
  });

  it('arrondit la position au mètre et n’écrit jamais « −0 »', () => {
    expect(plain(formatPosition({ x: 149, y: -49, z: 150 }))).toBe('x 1 m · y 0 m · z 2 m');
  });

  it('écrit un pourcentage à partir d’un rapport', () => {
    expect(formatRatio(0.88888)).toBe('88,9 %');
    expect(formatRatio(1)).toBe('100 %');
    expect(formatRatio(0)).toBe('0 %');
    expect(formatRatio(2)).toBe('200 %');
  });

  it('écrit des mégawatts en fr-FR', () => {
    expect(formatMegawatts(840)).toBe('840 MW');
    expect(formatMegawatts(0.1)).toBe('0,1 MW');
    expect(plain(formatMegawatts(1234.5))).toBe('1 234,5 MW');
  });

  it('n’écrit jamais « -0 » pour un rapport, une puissance ou un débit nuls ou arrondis à zéro', () => {
    expect(plain(formatRatio(-0))).toBe('0 %');
    expect(formatRatio(-0.0001)).toBe('0 %');
    expect(formatMegawatts(-0)).toBe('0 MW');
    expect(formatMegawatts(-0.001)).toBe('0 MW');
    expect(formatMegawatts(-5)).not.toBe('0 MW');
    expect(formatSigned(-0.001)).toBe('0');
  });

  it('signe un nombre : plus, vrai moins, rien pour zéro', () => {
    expect(formatSigned(12)).toBe('+12');
    expect(formatSigned(-12.5)).toBe('−12,5');
    expect(formatSigned(0)).toBe('0');
    expect(formatSigned(-0.001)).toBe('0');
  });

  it('signe un écart de puissance', () => {
    expect(formatSignedMegawatts(230)).toBe('+230 MW');
    expect(formatSignedMegawatts(-50)).toBe('−50 MW');
    expect(formatSignedMegawatts(0)).toBe('0 MW');
  });

  describe('résumés des en-têtes de « Mon usine »', () => {
    const line = (netPerMinute: number, productionUnknown = false): FactoryItemBalanceDto => ({
      itemId: 'Desc_X_C',
      producedPerMinute: 0,
      consumedPerMinute: 0,
      netPerMinute,
      productionUnknown,
    });
    const group = (count: number, lostItemId: string | null, lostPerMinute: number | null): FactoryUnderusedGroupDto =>
      ({ count, lostItemId, lostPerMinute }) as FactoryUnderusedGroupDto;
    const loss = (itemId: string, rate: number) => ({ rate: `${rate} /min`, itemName: itemId });
    /** Texte d'un résumé, et ses segments en police à chasse fixe (les nombres seuls). */
    const texts = (parts: SummaryPart[]) => parts.map(item => plain(item.segments.map(segment => segment.text).join('')));
    const monos = (parts: SummaryPart[]) =>
      parts.map(item => item.segments.filter(segment => segment.mono).map(segment => plain(segment.text)));

    it('compte comme déficit un net négatif après l’arrondi affiché, production connue', () => {
      expect(isDeficit(line(-2.5))).toBe(true);
      expect(isDeficit(line(-0.004))).toBe(false);
      expect(isDeficit(line(0))).toBe(false);
      expect(isDeficit(line(5))).toBe(false);
      expect(isDeficit(line(-240, true))).toBe(false);
    });

    it('résume le bilan : items en déficit, ou aucun', () => {
      expect(texts(formatBalanceSummary([line(-2.5), line(-1), line(4)]))).toEqual(['2 items en déficit']);
      expect(texts(formatBalanceSummary([line(-2.5)]))).toEqual(['1 item en déficit']);
      expect(texts(formatBalanceSummary([line(0), line(3)]))).toEqual(['Aucun item en déficit']);
      expect(texts(formatBalanceSummary([]))).toEqual(['Aucun item en déficit']);
    });

    it('ajoute les items en production inconnue au résumé du bilan', () => {
      expect(texts(formatBalanceSummary([line(-2.5), line(-240, true), line(-1, true)]))).toEqual([
        '1 item en déficit',
        '2 en production inconnue',
      ]);
      expect(texts(formatBalanceSummary([line(-240, true)]))).toEqual(['Aucun item en déficit', '1 en production inconnue']);
    });

    it('n’écrit en police à chasse fixe que les nombres du résumé du bilan', () => {
      expect(monos(formatBalanceSummary([line(-2.5), line(-240, true)]))).toEqual([['1'], ['1']]);
      expect(monos(formatBalanceSummary([line(3)]))).toEqual([[]]);
    });

    it('écrit une perte avec « de », ou l’élision « d’ » devant une voyelle', () => {
      expect(formatLoss('40 /min', 'Plastique')).toBe('−40 /min de Plastique');
      expect(formatLoss('540 m³/min', 'Eau')).toBe('−540 m³/min d’Eau');
      expect(formatLoss('3 /min', 'Huile')).toBe('−3 /min d’Huile');
      expect(formatLoss('3 /min', 'Électro')).toBe('−3 /min d’Électro');
    });

    it('résume les machines : leur nombre total et la plus grosse perte du groupe en tête', () => {
      const summary = formatMachinesSummary([group(3, 'Eau', 540), group(1, 'Plastique', 2)], loss);

      expect(texts(summary)).toEqual(['4 machines', 'plus grosse perte : −540 /min d’Eau']);
      expect(monos(summary)).toEqual([['4'], ['−540 /min']]);
      expect(texts(formatMachinesSummary([group(1, 'Plastique', 2)], loss))).toEqual([
        '1 machine',
        'plus grosse perte : −2 /min de Plastique',
      ]);
    });

    it('saute un groupe sans perte lue pour la plus grosse perte, et l’omet si aucun n’en a', () => {
      expect(texts(formatMachinesSummary([group(2, null, null), group(1, 'Plastique', 2)], loss))).toEqual([
        '3 machines',
        'plus grosse perte : −2 /min de Plastique',
      ]);
      expect(texts(formatMachinesSummary([group(2, null, null)], loss))).toEqual(['2 machines']);
    });

    it('dit, comme le panneau, qu’aucune machine n’est arrêtée ou sous-utilisée quand il n’y a aucun groupe', () => {
      expect(texts(formatMachinesSummary([], loss))).toEqual(['Aucune machine arrêtée ou sous-utilisée']);
      expect(monos(formatMachinesSummary([], loss))).toEqual([[]]);
    });

    it('résume l’électricité : écart signé, puissance produite et consommée en MW', () => {
      const power = { producedMW: 1030, consumedAverageMW: 625, balanceMW: 405 } as FactoryPowerDto;

      const summary = formatPowerSummary(power);

      expect(texts(summary)).toEqual(['+405 MW', '1 030 MW produits / 625 MW consommés']);
      expect(monos(summary)).toEqual([['+405 MW'], ['1 030 MW', '625 MW']]);
      expect(summary.map(item => item.negative)).toEqual([false, false]);
    });

    it('signale un écart négatif, et pas un écart arrondi à zéro', () => {
      const power = (balanceMW: number) => ({ producedMW: 100, consumedAverageMW: 150, balanceMW }) as FactoryPowerDto;

      expect(texts(formatPowerSummary(power(-50)))[0]).toBe('−50 MW');
      expect(formatPowerSummary(power(-50))[0].negative).toBe(true);
      expect(texts(formatPowerSummary(power(-0.001)))[0]).toBe('0 MW');
      expect(formatPowerSummary(power(-0.001))[0].negative).toBe(false);
    });

    it('donne le texte complet d’un résumé pour l’infobulle, ses éléments séparés par « · »', () => {
      const summary = formatMachinesSummary([group(3, 'Eau', 540)], loss);

      expect(summaryTitle(summary)).toBe('3 machines · plus grosse perte : −540 /min d’Eau');
    });
  });
});
