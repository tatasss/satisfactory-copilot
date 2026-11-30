import { itemInfos, itemName, itemRate } from './item-infos';

describe('itemInfos', () => {
  const infos = itemInfos([
    { id: 'Desc_Plastic_C', name: 'Plastique', form: 'SOLID' },
    { id: 'Desc_LiquidOil_C', name: 'Pétrole brut', form: 'LIQUID' },
    { id: 'Desc_TwinA_C', name: 'Jumeau', form: 'SOLID' },
    { id: 'Desc_TwinB_C', name: 'Jumeau', form: 'LIQUID' },
  ]);

  it('donne le nom d’un item, suivi de sa forme quand un autre item porte le même nom (D-110)', () => {
    expect(itemName(infos, 'Desc_Plastic_C')).toBe('Plastique');
    expect(itemName(infos, 'Desc_TwinA_C')).toBe('Jumeau (solide)');
    expect(itemName(infos, 'Desc_TwinB_C')).toBe('Jumeau (liquide)');
  });

  it('retombe sur l’id d’un item que le catalogue ne connaît pas (encore)', () => {
    expect(itemName(infos, 'Desc_Mystery_C')).toBe('Desc_Mystery_C');
    expect(itemName(itemInfos([]), 'Desc_Plastic_C')).toBe('Desc_Plastic_C');
  });

  it('écrit un débit dans l’unité de la forme de l’item', () => {
    expect(itemRate(infos, 'Desc_Plastic_C', 12.5)).toBe('12,5 /min');
    expect(itemRate(infos, 'Desc_LiquidOil_C', 240)).toBe('240 m³/min');
  });

  it('écrit un débit en /min quand la forme est inconnue, et ne l’arrondit pas à zéro (D-82)', () => {
    expect(itemRate(infos, 'Desc_Mystery_C', 3)).toBe('3 /min');
    expect(itemRate(infos, 'Desc_Plastic_C', 0.004567)).toBe('0,0046 /min');
  });
});
