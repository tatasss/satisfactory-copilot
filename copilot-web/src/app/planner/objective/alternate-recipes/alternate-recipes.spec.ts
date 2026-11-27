import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatChipListboxHarness } from '@angular/material/chips/testing';
import { MatSlideToggleHarness } from '@angular/material/slide-toggle/testing';
import { disabled, form } from '@angular/forms/signals';

import type { AlternateRecipeDto } from '../../../api/generated';
import { ALTERNATES } from '../../../testing/samples';
import { AlternateRecipes } from './alternate-recipes';

@Component({
  imports: [AlternateRecipes],
  template: `
    <app-alternate-recipes
      [enabled]="f.alternatesEnabled"
      [selected]="f.alternateIds"
      [alternates]="alternates()"
      [relevantItemIds]="relevantItemIds()"
      [serverError]="serverError()"
    />
  `,
})
class Host {
  readonly model = signal({ alternatesEnabled: false, alternateIds: [] as string[] });
  readonly f = form(this.model, path => {
    disabled(path.alternateIds, ({ valueOf }) => !valueOf(path.alternatesEnabled));
  });
  readonly alternates = signal<AlternateRecipeDto[]>(ALTERNATES);
  readonly relevantItemIds = signal(new Set<string>(['Desc_Computer_C']));
  readonly serverError = signal<string | undefined>(undefined);
}

describe('AlternateRecipes', () => {
  let loader: HarnessLoader;
  let host: Host;
  let element: HTMLElement;
  let fixture: ComponentFixture<Host>;

  const chipTexts = async () => {
    const chips = await (await loader.getHarness(MatChipListboxHarness)).getChips();
    return Promise.all(chips.map(chip => chip.getText()));
  };

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    loader = TestbedHarnessEnvironment.loader(fixture);
    host = fixture.componentInstance;
    element = fixture.nativeElement;
    await fixture.whenStable();
  });

  it('compte les alternatives débloquables', () => {
    expect(element.textContent).toContain('3 débloquables via les disques durs');
  });

  it('propose les alternatives de l’objectif et celles des items du plan', async () => {
    expect(await chipTexts()).toEqual(['Ordinateur en caterium']);

    host.relevantItemIds.set(new Set(['Desc_Computer_C', 'Desc_Plastic_C']));

    expect(await chipTexts()).toEqual(['Ordinateur en caterium', 'Plastique recyclé']);
  });

  it('garde visibles mais désactivées les chips quand le switch est désactivé', async () => {
    const listbox = await loader.getHarness(MatChipListboxHarness);

    expect(await listbox.isDisabled()).toBe(true);
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();
    expect(await listbox.isDisabled()).toBe(false);
  });

  it('garde la sélection quand on désactive le switch', async () => {
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();
    await (await (await loader.getHarness(MatChipListboxHarness)).getChips())[0].select();
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();

    expect(host.model().alternateIds).toEqual(['Recipe_Alternate_Computer_1_C']);
  });

  it('ajoute et coche une alternative choisie dans le champ', async () => {
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();
    const add = await loader.getHarness(MatAutocompleteHarness);
    await add.enterText('électro');
    await add.selectOption({ text: 'Barre électromagnétique alternative' });

    expect(host.model().alternateIds).toEqual(['Recipe_Alternate_ElectroAluminumScrap_C']);
    expect(await chipTexts()).toEqual(['Ordinateur en caterium', 'Barre électromagnétique alternative']);
    expect(await add.getValue()).toBe('');
  });

  it('vide le champ après un ajout choisi sans rien taper', async () => {
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();
    const add = await loader.getHarness(MatAutocompleteHarness);
    await add.focus();
    await add.selectOption({ text: 'Plastique recyclé' });

    expect(host.model().alternateIds).toEqual(['Recipe_Alternate_RecycledPlastic_C']);
    expect(await add.getValue()).toBe('');
  });

  it('affiche l’erreur de champ du serveur sous les chips', async () => {
    host.serverError.set('recette inconnue');
    await fixture.whenStable();

    expect(element.querySelector('.alternates-error')?.textContent).toContain('recette inconnue');
  });
});
