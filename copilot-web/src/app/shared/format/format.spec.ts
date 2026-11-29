import { formatNumber, itemLabels, formatPercent, formatPower, formatQuantity, formatRate, planTitle, pluralLabel, rateUnit } from './format';

// Les espaces insécables de fr-FR (U+202F) sont normalisés pour la lisibilité des attentes.
const NO_BREAK_SPACES = new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g');
const plain = (text: string) => text.replace(NO_BREAK_SPACES, ' ');

describe('formatage fr-FR', () => {
  it('garde au plus deux décimales, sans zéros inutiles', () => {
    expect(formatNumber(2.6666)).toBe('2,67');
    expect(formatNumber(120)).toBe('120');
    expect(formatNumber(0.5)).toBe('0,5');
    expect(formatNumber(24.000001)).toBe('24');
    expect(plain(formatNumber(1234.5))).toBe('1 234,5');
  });

  it('écrit un débit en /min pour un solide et en m³/min pour un fluide', () => {
    expect(formatRate(120, 'SOLID')).toBe('120 /min');
    expect(formatRate(240, 'LIQUID')).toBe('240 m³/min');
    expect(formatRate(12.5, 'GAS')).toBe('12,5 m³/min');
  });

  it('écrit une puissance fixe avec ≈ et un intervalle avec un tiret', () => {
    expect(formatPower({ min: 438.04, max: 438.04 })).toBe('≈ 438,04 MW');
    expect(formatPower({ min: 400, max: 520.5 })).toBe('400 – 520,5 MW');
    expect(formatPower({ min: 110, max: 110 }, false)).toBe('110 MW');
  });

  it('écrit un pourcentage avec une décimale au plus', () => {
    expect(formatPercent(88.8888)).toBe('88,9 %');
    expect(formatPercent(100)).toBe('100 %');
  });

  it('ajoute le pluriel entre parenthèses à un solide de débit au moins 2', () => {
    expect(pluralLabel('Ordinateur', 5, 'SOLID')).toBe('Ordinateur(s)');
    expect(pluralLabel('Ordinateur', 1, 'SOLID')).toBe('Ordinateur');
    expect(pluralLabel('Ordinateur', 1.5, 'SOLID')).toBe('Ordinateur');
    expect(pluralLabel('Pétrole brut', 240, 'LIQUID')).toBe('Pétrole brut');
  });

  it('titre le plan avec le débit et le nom accordé de l’objectif soumis', () => {
    expect(planTitle({ id: 'Desc_Computer_C', name: 'Ordinateur', form: 'SOLID' }, 5)).toBe('5 Ordinateur(s) /min');
    expect(planTitle({ id: 'Desc_LiquidOil_C', name: 'Pétrole brut', form: 'LIQUID' }, 240)).toBe('240 m³/min Pétrole brut');
  });

  it('titre un plan à très petit débit avec deux chiffres significatifs plutôt que 0 (D-82)', () => {
    expect(planTitle({ id: 'Desc_IronPlate_C', name: 'Plaque', form: 'SOLID' }, 0.003412)).toBe('0,0034 Plaque /min');
    expect(planTitle({ id: 'Desc_Water_C', name: 'Eau', form: 'LIQUID' }, 0.00071)).toBe('0,00071 m³/min Eau');
  });

  it('accorde le nom au débit affiché, pas au débit exact', () => {
    expect(planTitle({ id: 'Desc_Computer_C', name: 'Ordinateur', form: 'SOLID' }, 1.996)).toBe('2 Ordinateur(s) /min');
  });

  it('écrit une quantité avec deux décimales, ou deux chiffres significatifs sous 0,01 sans être nulle', () => {
    expect(formatQuantity(262.456)).toBe('262,46');
    expect(formatQuantity(0.004567)).toBe('0,0046');
    expect(formatQuantity(0)).toBe('0');
  });

  it('donne l’unité d’un débit selon la forme de l’item', () => {
    expect(rateUnit('SOLID')).toBe('/min');
    expect(rateUnit('LIQUID')).toBe('m³/min');
    expect(rateUnit('GAS')).toBe('m³/min');
  });
});

describe('itemLabels (D-110)', () => {
  it('garde le nom seul d’un item dont le nom est unique', () => {
    const labels = itemLabels([
      { id: 'a', name: 'Fer', form: 'SOLID' },
      { id: 'b', name: 'Eau', form: 'LIQUID' },
    ]);

    expect(labels.get('a')).toBe('Fer');
    expect(labels.get('b')).toBe('Eau');
  });

  it('ajoute la forme aux items dont le nom est le même, sans tenir compte des accents ni de la casse', () => {
    const labels = itemLabels([
      { id: 'a', name: 'Azote', form: 'SOLID' },
      { id: 'b', name: 'azote', form: 'LIQUID' },
      { id: 'c', name: 'Azoté', form: 'GAS' },
      { id: 'd', name: 'Fer', form: 'SOLID' },
    ]);

    expect([...labels.values()]).toEqual(['Azote (solide)', 'azote (liquide)', 'Azoté (gaz)', 'Fer']);
  });
});
