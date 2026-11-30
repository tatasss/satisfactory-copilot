import { TestBed } from '@angular/core/testing';

import type { FactoryIgnoredDto } from '../../api/generated';
import { FACTORY_REPORT } from '../../testing/samples';
import { visibleText } from '../test-helpers';
import { IgnoredSummary } from './ignored-summary';

describe('IgnoredSummary', () => {
  const render = (ignored: FactoryIgnoredDto = FACTORY_REPORT.ignored): HTMLElement => {
    const fixture = TestBed.createComponent(IgnoredSummary);
    fixture.componentRef.setInput('ignored', ignored);
    fixture.detectChanges();
    return fixture.nativeElement;
  };

  it('résume en une ligne ce que le catalogue ne connaît pas', () => {
    expect(visibleText(render().querySelector('summary'))).toBe('Absents du catalogue, ignorés : 1 recette, 1 machine, 4 schematics');
  });

  it('accorde les noms au pluriel et omet ce qui est à zéro', () => {
    const element = render({
      noRecipe: [],
      unknownMachines: [
        { id: 'Build_A_C', name: null, count: 1 },
        { id: 'Build_B_C', name: null, count: 5 },
      ],
      unknownRecipes: [],
      unknownSchematics: 1,
    });

    expect(visibleText(element.querySelector('summary'))).toBe('Absents du catalogue, ignorés : 2 machines, 1 schematic');
  });

  it('est replié au départ et donne, une fois déplié, les ids avec le nombre de machines concernées', () => {
    const element = render();
    const details = element.querySelector('details');

    expect(details?.open).toBe(false);
    expect([...element.querySelectorAll('li')].map(line => visibleText(line))).toEqual([
      'Recette Recipe_Modded_C : 2 machines',
      'Machine Build_Mystery_C : 1 machine',
      '4 schematics',
    ]);
  });

  it('n’affiche rien quand le catalogue connaît tout', () => {
    const element = render({ noRecipe: [], unknownMachines: [], unknownRecipes: [], unknownSchematics: 0 });

    expect(element.querySelector('details')).toBeNull();
  });

  it('ne compte pas les machines sans recette parmi les éléments inconnus du catalogue', () => {
    const element = render({ ...FACTORY_REPORT.ignored, unknownMachines: [], unknownRecipes: [], unknownSchematics: 0 });

    expect(element.querySelector('details')).toBeNull();
  });
});
