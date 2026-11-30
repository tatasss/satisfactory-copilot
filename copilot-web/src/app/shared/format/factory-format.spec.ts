import { formatMegawatts, formatPosition, formatRatio, formatSigned, formatSignedMegawatts } from './factory-format';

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
});
