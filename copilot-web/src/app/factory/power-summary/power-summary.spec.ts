import { TestBed } from '@angular/core/testing';

import type { FactoryPowerDto } from '../../api/generated';
import { FACTORY_REPORT } from '../../testing/samples';
import { visibleText } from '../test-helpers';
import { PowerSummary } from './power-summary';

describe('PowerSummary', () => {
  const render = (power: FactoryPowerDto = FACTORY_REPORT.power): HTMLElement => {
    const fixture = TestBed.createComponent(PowerSummary);
    fixture.componentRef.setInput('power', power);
    fixture.detectChanges();
    return fixture.nativeElement;
  };

  it('affiche les cartes Produite, Consommée et Écart', () => {
    const element = render();

    expect(visibleText(element.querySelector('.card.produced'))).toBe('Produite 840 MW capacité 900 MW');
    expect(visibleText(element.querySelector('.card.consumed'))).toBe('Consommée 590 – 630 MW à l’horloge : 700 – 760 MW');
    expect(visibleText(element.querySelector('.card.balance'))).toBe('Écart +230 MW produite moins consommée (moyenne)');
  });

  it('écrit une consommation fixe sans plage, et sans « moyenne » dans l’écart', () => {
    const element = render({
      ...FACTORY_REPORT.power,
      consumedMinMW: 610,
      consumedMaxMW: 610,
      clockedMinMW: 700,
      clockedMaxMW: 700,
    });

    expect(visibleText(element.querySelector('.card.consumed'))).toBe('Consommée 610 MW à l’horloge : 700 MW');
    expect(visibleText(element.querySelector('.card.balance .hint'))).toBe('produite moins consommée');
  });

  it('colore en erreur un écart négatif, et lui seul', () => {
    const deficit = render({ ...FACTORY_REPORT.power, balanceMW: -50 });

    expect(visibleText(deficit.querySelector('.card.balance .value'))).toBe('−50 MW');
    expect(deficit.querySelector('.card.balance .value')?.classList).toContain('negative');
    expect(render().querySelector('.negative')).toBeNull();
  });

  it('répartit la production par générateur, avec sa capacité', () => {
    const element = render();

    expect([...element.querySelectorAll('.production li')].map(line => visibleText(line))).toEqual([
      '6 × Générateur à charbon 840 MW capacité 900 MW',
    ]);
  });

  it('répartit la consommation par machine, avec la plage des machines à puissance variable (D-10)', () => {
    const element = render();

    expect([...element.querySelectorAll('.consumption li')].map(line => visibleText(line))).toEqual([
      '2 × Façonneuse 400 – 440 MW',
      '5 × Build_ConstructorMk1_C (absent des données du jeu) 190 MW',
    ]);
  });

  it('n’affiche pas de répartition de production sans générateur mesuré', () => {
    const element = render({ ...FACTORY_REPORT.power, production: [], producedMW: 0, capacityMW: 0, balanceMW: -610 });

    expect(element.querySelector('.production')).toBeNull();
  });

  it('rappelle que le carburant des générateurs n’est pas compté dans le bilan des items (D-124)', () => {
    expect(visibleText(render().querySelector('.fuel-note'))).toBe(
      'Le carburant brûlé par les générateurs n’est pas compté dans le bilan par item (charbon, biomasse…).',
    );
  });

  it('signale les machines et générateurs non mesurés, comptés à part', () => {
    const element = render({
      ...FACTORY_REPORT.power,
      unmeasuredCapacityMW: 75,
      unmeasuredClockedMinMW: 4,
      unmeasuredClockedMaxMW: 6,
    });

    expect(visibleText(element.querySelector('.unmeasured-note'))).toBe(
      'Non mesurés, comptés à part : des machines (4 – 6 MW à l’horloge), des générateurs (75 MW de capacité).',
    );
  });

  it('n’écrit ni plage ni « moyenne » quand les bornes arrondies sont égales', () => {
    const element = render({ ...FACTORY_REPORT.power, consumedMinMW: 610.001, consumedMaxMW: 610.004 });

    expect(visibleText(element.querySelector('.card.consumed .value'))).toBe('610 MW');
    expect(visibleText(element.querySelector('.card.balance .hint'))).toBe('produite moins consommée');
  });

  it('signale un générateur ou une machine absent des données du jeu, par son id', () => {
    const element = render({
      ...FACTORY_REPORT.power,
      production: [{ machineId: 'Build_X_C', machineName: null, count: 2, capacityMW: 10, producedMW: 8 }],
    });

    expect(visibleText(element.querySelector('.production li .name'))).toBe('2 × Build_X_C (absent des données du jeu)');
    expect(visibleText(element.querySelector('.consumption li:last-child .name'))).toBe(
      '5 × Build_ConstructorMk1_C (absent des données du jeu)',
    );
  });

  it('n’affiche pas la note des non mesurés quand tout est mesuré', () => {
    expect(render().querySelector('.unmeasured-note')).toBeNull();
  });
});
