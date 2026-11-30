import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';

import type { FactoryUnderusedGroupDto } from '../../api/generated';
import { FACTORY_REPORT, ITEMS } from '../../testing/samples';
import { itemInfos } from '../item-infos';
import { visibleText } from '../test-helpers';
import { UnderusedList } from './underused-list';

describe('UnderusedList', () => {
  const mount = (overrides: Partial<{ groups: FactoryUnderusedGroupDto[]; noRecipe: typeof FACTORY_REPORT.ignored.noRecipe }> = {}) => {
    const fixture = TestBed.createComponent(UnderusedList);
    fixture.componentRef.setInput('groups', overrides.groups ?? FACTORY_REPORT.underused);
    fixture.componentRef.setInput('extractors', FACTORY_REPORT.extractors);
    fixture.componentRef.setInput('unmeasured', FACTORY_REPORT.unmeasured);
    fixture.componentRef.setInput('noRecipe', overrides.noRecipe ?? FACTORY_REPORT.ignored.noRecipe);
    fixture.componentRef.setInput('items', itemInfos(ITEMS));
    fixture.detectChanges();
    return fixture;
  };

  const panels = (fixture: ReturnType<typeof mount>) =>
    TestbedHarnessEnvironment.loader(fixture).getAllHarnesses(MatExpansionPanelHarness);

  const rowsOf = (fixture: ReturnType<typeof mount>, panelIndex: number) =>
    [...(fixture.nativeElement as HTMLElement).querySelectorAll('mat-expansion-panel')[panelIndex].querySelectorAll('tbody tr')].map(
      row => [...row.querySelectorAll('td')].map(cell => visibleText(cell)),
    );

  it('résume les extracteurs par machine et ressource, avec leurs machines sous-utilisées', () => {
    const element: HTMLElement = mount().nativeElement;

    expect([...element.querySelectorAll('.extractors li')].map(line => visibleText(line))).toEqual([
      '8 × Foreuse Mk.2 — Minerai de cuivre, dont 3 sous-utilisées',
      '2 × Puits de pétrole — Pétrole brut',
    ]);
  });

  it('accorde « sous-utilisée » quand une seule machine l’est', () => {
    const fixture = TestBed.createComponent(UnderusedList);
    fixture.componentRef.setInput('groups', []);
    fixture.componentRef.setInput('extractors', [{ ...FACTORY_REPORT.extractors[0], underusedCount: 1 }]);
    fixture.componentRef.setInput('unmeasured', { recipes: [], machines: [] });
    fixture.componentRef.setInput('noRecipe', []);
    fixture.componentRef.setInput('items', itemInfos(ITEMS));
    fixture.detectChanges();

    expect(visibleText(fixture.nativeElement.querySelector('.extractors li'))).toBe(
      '8 × Foreuse Mk.2 — Minerai de cuivre, dont 1 sous-utilisée',
    );
  });

  it('place les groupes d’extracteurs avant les groupes de recettes, un panneau par groupe', async () => {
    const found = await panels(mount());

    expect(await Promise.all(found.map(panel => panel.getTitle()))).toEqual([
      '3 × Foreuse Mk.2 — Minerai de cuivre',
      '3 × Raffinerie — Plastique',
      '1 × Assembleuse — Circuit imprimé',
    ]);
  });

  it('chiffre la production perdue de chaque groupe, ou dit qu’elle n’est pas lue pour un extracteur', async () => {
    const found = await panels(mount());

    expect(await Promise.all(found.map(panel => panel.getDescription()))).toEqual([
      'production non lue',
      '−40 /min de Plastique',
      '−0,0046 /min de Circuit imprimé',
    ]);
  });

  it('ne rend les machines d’un groupe qu’une fois son panneau déplié', async () => {
    const fixture = mount();
    const [, refineries] = await panels(fixture);

    expect(rowsOf(fixture, 1)).toEqual([]);
    await refineries.expand();

    expect(rowsOf(fixture, 1)).toHaveLength(3);
  });

  it('montre pour chaque machine sa productivité, son horloge, sa cause et sa position en mètres', async () => {
    const fixture = mount();
    const [, refineries] = await panels(fixture);
    await refineries.expand();

    expect(rowsOf(fixture, 1)).toEqual([
      ['2 %', '100 %', 'En manque d’entrée : Pétrole brut', 'x 1 234 m · y −3 456 m · z 12 m'],
      ['50 %', '150 %', 'Sortie bloquée', 'x 0 m · y 50 m · z −3 m'],
      ['88,9 %', '100 %', 'Sortie bloquée', 'x 100 m · y 200 m · z 300 m'],
    ]);
  });

  describe('impression', () => {
    it('déplie tous les groupes avant d’imprimer pour que leurs machines soient rendues, puis les remet comme avant', async () => {
      const fixture = mount();
      const [extractors, refineries, assembler] = await panels(fixture);
      await refineries.expand();

      window.dispatchEvent(new Event('beforeprint'));
      expect(await Promise.all([extractors, refineries, assembler].map(panel => panel.isExpanded()))).toEqual([true, true, true]);
      expect(rowsOf(fixture, 0).length).toBeGreaterThan(0);
      expect(rowsOf(fixture, 2).length).toBeGreaterThan(0);

      window.dispatchEvent(new Event('afterprint'));
      expect(await Promise.all([extractors, refineries, assembler].map(panel => panel.isExpanded()))).toEqual([false, true, false]);
    });

    it('ne réécoute plus l’impression une fois détruit', () => {
      const fixture = mount();
      const tick = vi.spyOn(TestBed.inject(ApplicationRef), 'tick');
      fixture.destroy();

      window.dispatchEvent(new Event('beforeprint'));

      expect(tick).not.toHaveBeenCalled();
    });
  });

  it('nomme la colonne de chaque valeur d’une machine', async () => {
    const fixture = mount();
    const [, refineries] = await panels(fixture);
    await refineries.expand();
    const headers = [...(fixture.nativeElement as HTMLElement).querySelectorAll('mat-expansion-panel')[1].querySelectorAll('th')];

    expect(headers.map(header => visibleText(header))).toEqual(['Productivité', 'Horloge', 'Cause', 'Position']);
    expect(headers.every(header => header.getAttribute('scope') === 'col')).toBe(true);
  });

  it('n’invente pas de cause pour une machine qui n’en a pas de lisible', async () => {
    const [group] = FACTORY_REPORT.underused;
    // Le contrat annonce toujours une cause, mais un extracteur à la sortie vide n'en a aucune (D-123).
    const withoutCause = { ...group.machines[1], cause: null as unknown as 'OUTPUT_BLOCKED' };
    const fixture = mount({ groups: [{ ...group, machines: [withoutCause] }] });
    const [panel] = await panels(fixture);
    await panel.expand();

    expect(rowsOf(fixture, 0)[0][2]).toBe('Aucune cause lisible');
  });

  it('donne l’id de la machine ou de la recette quand le catalogue ne la connaît pas', async () => {
    const [group] = FACTORY_REPORT.underused;
    const fixture = mount({ groups: [{ ...group, machineName: null, recipeName: null }] });
    const [panel] = await panels(fixture);

    expect(await panel.getTitle()).toBe('3 × Build_OilRefinery_C (absent des données du jeu) — Recipe_Plastic_C');
  });

  it('met en police à chasse fixe le nombre de machines du titre d’un groupe', () => {
    const fixture = mount();

    const count = (fixture.nativeElement as HTMLElement).querySelector('mat-panel-title .count');
    expect(visibleText(count)).toBe('3 ×');
  });

  it('liste en une ligne les machines non mesurées, hors bilan, et celles sans recette', () => {
    const element: HTMLElement = mount().nativeElement;

    expect(visibleText(element.querySelector('.unmeasured'))).toBe('Non mesurées, hors bilan : 2 × Ordinateur, 1 × Foreuse Mk.2.');
    expect(visibleText(element.querySelector('.no-recipe'))).toBe('Sans recette : 1 × Constructeur.');
  });

  it('n’affiche ni ligne de non mesurées ni ligne de sans recette quand il n’y en a pas', () => {
    const fixture = TestBed.createComponent(UnderusedList);
    fixture.componentRef.setInput('groups', []);
    fixture.componentRef.setInput('extractors', []);
    fixture.componentRef.setInput('unmeasured', { recipes: [], machines: [] });
    fixture.componentRef.setInput('noRecipe', []);
    fixture.componentRef.setInput('items', itemInfos(ITEMS));
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    expect(element.querySelector('.unmeasured')).toBeNull();
    expect(element.querySelector('.no-recipe')).toBeNull();
    expect(element.querySelector('.extractors')).toBeNull();
    expect(visibleText(element)).toBe('Aucune machine arrêtée ou sous-utilisée.');
  });
});
