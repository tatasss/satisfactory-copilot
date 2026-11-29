import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatChipHarness, MatChipListboxHarness, MatChipSetHarness } from '@angular/material/chips/testing';
import { MatSlideToggleHarness } from '@angular/material/slide-toggle/testing';
import { disabled, form } from '@angular/forms/signals';

import type { AlternateRecipeDto, RecipeRefDto } from '../../../api/generated';
import { ALTERNATES } from '../../../testing/samples';
import { AlternateRecipes, foldChips } from './alternate-recipes';

@Component({
  imports: [AlternateRecipes],
  template: `
    <app-alternate-recipes
      [enabled]="f.alternatesEnabled"
      [selected]="f.alternateIds"
      [alternates]="alternates()"
      [relevantItemIds]="relevantItemIds()"
      [serverError]="serverError()"
      [granted]="granted()"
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
  readonly granted = signal<RecipeRefDto[]>([]);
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

  describe('repli de la liste (D-69)', () => {
    /** 19 alternatives de l'Ordinateur, nommées « Alternative 1 » à « Alternative 19 », plus une hors plan. */
    const many: AlternateRecipeDto[] = [
      ...Array.from({ length: 19 }, (_, i) => ({
        ...ALTERNATES[0],
        id: `Recipe_Alternate_Many_${i + 1}_C`,
        name: `Alternative ${i + 1}`,
      })),
      ALTERNATES[2],
    ];
    const names = (from: number, to: number) =>
      Array.from({ length: to - from + 1 }, (_, i) => `Alternative ${from + i}`);
    const foldButton = () => element.querySelector<HTMLButtonElement>('button.fold-toggle');

    const showMany = async () => {
      host.alternates.set(many);
      await fixture.whenStable();
    };

    it('n’affiche pas de bouton avec 6 chips ou moins', async () => {
      host.alternates.set(many.slice(0, 6));
      await fixture.whenStable();

      expect(await chipTexts()).toEqual(names(1, 6));
      expect(foldButton()).toBeNull();
    });

    it('replie une longue liste sur ses 6 premières chips', async () => {
      await showMany();

      expect(await chipTexts()).toEqual(names(1, 6));
      expect(foldButton()?.textContent?.trim()).toBe('Voir les 13 autres');
    });

    it('accorde le libellé du bouton pour une seule chip cachée', async () => {
      host.alternates.set(many.slice(0, 7));
      await fixture.whenStable();

      expect(foldButton()?.textContent?.trim()).toBe('Voir 1 autre');
    });

    it('déplie puis replie la liste avec le bouton', async () => {
      await showMany();

      foldButton()?.click();
      await fixture.whenStable();
      expect(await chipTexts()).toEqual(names(1, 19));
      // Libellé qui dit l'action, sans aria-expanded (« Réduire la liste, développé » serait ambigu).
      expect(foldButton()?.textContent?.trim()).toBe('Réduire la liste');
      expect(foldButton()?.hasAttribute('aria-expanded')).toBe(false);

      foldButton()?.click();
      await fixture.whenStable();
      expect(await chipTexts()).toEqual(names(1, 6));
    });

    it('relie le bouton à la liste qu’il déplie', async () => {
      await showMany();

      const listId = element.querySelector('mat-chip-listbox')?.id;
      expect(listId).toBeTruthy();
      expect(foldButton()?.getAttribute('aria-controls')).toBe(listId);
    });

    it('garde visible une chip cochée au-delà de la sixième', async () => {
      host.model.update(model => ({ ...model, alternateIds: ['Recipe_Alternate_Many_15_C'] }));
      await showMany();

      expect(await chipTexts()).toEqual([...names(1, 6), 'Alternative 15']);
      expect(foldButton()?.textContent?.trim()).toBe('Voir les 12 autres');
    });

    it('garde sous le pointeur une chip décochée au-delà de la sixième, jusqu’au prochain repli', async () => {
      host.model.update(model => ({
        ...model,
        alternatesEnabled: true,
        alternateIds: ['Recipe_Alternate_Many_15_C'],
      }));
      await showMany();

      await (await (await loader.getHarness(MatChipListboxHarness)).getChips())[6].deselect();

      expect(host.model().alternateIds).toEqual([]);
      expect(await chipTexts()).toEqual([...names(1, 6), 'Alternative 15']);

      foldButton()?.click();
      await fixture.whenStable();
      foldButton()?.click();
      await fixture.whenStable();
      expect(await chipTexts()).toEqual(names(1, 6));
    });

    it('ne cache aucune chip quand on ajoute par le champ une alternative classée parmi les six premières (D-109)', async () => {
      host.model.update(model => ({ ...model, alternatesEnabled: true }));
      host.alternates.set([...many.slice(0, 2), ALTERNATES[2], ...many.slice(2, 6)]);
      await fixture.whenStable();

      const add = await loader.getHarness(MatAutocompleteHarness);
      await add.enterText('électro');
      await add.selectOption({ text: 'Barre électromagnétique alternative' });

      expect(await chipTexts()).toEqual([...names(1, 2), 'Barre électromagnétique alternative', ...names(3, 6)]);
      expect(foldButton()).toBeNull();
    });

    it('compte une chip cochée de l’objectif dans les six premières (D-109)', async () => {
      host.model.update(model => ({ ...model, alternateIds: ['Recipe_Alternate_Many_2_C'] }));
      await showMany();

      expect(await chipTexts()).toEqual(names(1, 6));
      expect(foldButton()?.textContent?.trim()).toBe('Voir les 13 autres');
    });

    it('ne compte pas dans les chips cachées une alternative ajoutée, toujours visible (D-109)', async () => {
      host.model.update(model => ({ ...model, alternateIds: [ALTERNATES[2].id] }));
      host.alternates.set([ALTERNATES[2], ...many.slice(0, 7)]);
      await fixture.whenStable();

      expect(await chipTexts()).toEqual(['Barre électromagnétique alternative', ...names(1, 6)]);
      expect(foldButton()?.textContent?.trim()).toBe('Voir 1 autre');
    });

    it('ne déplace aucune chip quand on en coche une', async () => {
      host.model.update(model => ({ ...model, alternatesEnabled: true }));
      await showMany();

      await (await (await loader.getHarness(MatChipListboxHarness)).getChips())[3].select();

      expect(host.model().alternateIds).toEqual(['Recipe_Alternate_Many_4_C']);
      expect(await chipTexts()).toEqual(names(1, 6));
    });
  });

  describe('alternatives accordées par une recherche du MAM cochée (D-100)', () => {
    const ELECTRO = 'Recipe_Alternate_ElectroAluminumScrap_C';
    const ELECTRO_REF: RecipeRefDto = { id: ELECTRO, name: 'Barre électromagnétique alternative', alternate: true };
    const COMPUTER_REF: RecipeRefDto = { id: 'Recipe_Alternate_Computer_1_C', name: 'Ordinateur en caterium', alternate: true };
    const grantedChips = async () =>
      (await loader.getHarnessOrNull(MatChipSetHarness.with({ selector: '.granted-chips' })))?.getChips() ?? [];

    it('n’affiche aucun groupe tant que rien n’est accordé', async () => {
      expect(await grantedChips()).toEqual([]);
    });

    it('montre une alternative accordée, même hors de l’objectif et du plan, surlignée et non cliquable', async () => {
      host.granted.set([ELECTRO_REF]);
      await fixture.whenStable();

      const [chip] = (await grantedChips()) as MatChipHarness[];
      expect(await chip.getText()).toBe('Barre électromagnétique alternative');
      // Une mat-chip d'un mat-chip-set n'a ni case ni action : surlignée, elle se lit comme acquise.
      expect(await (await chip.host()).hasClass('mat-mdc-chip-highlighted')).toBe(true);
      expect(element.querySelector('.granted-chips [role="option"], .granted-chips button')).toBeNull();
      // Un mat-chip-set avec des chips a le rôle presentation : le groupe nommé est le conteneur.
      const group = element.querySelector('.granted');
      expect(group?.getAttribute('role')).toBe('group');
      expect(group?.getAttribute('aria-labelledby')).toBe('granted-title');
      expect(element.querySelector('#granted-title')?.textContent?.trim()).toBe(
        'Acquises par une recherche du MAM cochée',
      );
    });

    it('la montre même quand le switch des alternatives est désactivé', async () => {
      host.granted.set([ELECTRO_REF]);
      await fixture.whenStable();

      expect(host.model().alternatesEnabled).toBe(false);
      expect(await grantedChips()).toHaveLength(1);
    });

    it('la retire des chips à cocher et du champ d’ajout, sans la mettre dans la sélection', async () => {
      host.model.set({ alternatesEnabled: true, alternateIds: [] });
      host.granted.set([COMPUTER_REF, ELECTRO_REF]);
      await fixture.whenStable();

      expect(await chipTexts()).toEqual([]);
      expect(await grantedChips()).toHaveLength(2);
      const add = await loader.getHarness(MatAutocompleteHarness);
      await add.focus();
      const options = await Promise.all((await add.getOptions()).map(option => option.getText()));
      expect(options).not.toContain('Barre électromagnétique alternative');
      expect(options).not.toContain('Ordinateur en caterium');
      expect(host.model().alternateIds).toEqual([]);
    });

    it('laisse cochée dans la liste une alternative que l’utilisateur avait cochée lui-même', async () => {
      host.model.set({ alternatesEnabled: true, alternateIds: ['Recipe_Alternate_Computer_1_C'] });
      host.granted.set([COMPUTER_REF]);
      await fixture.whenStable();

      const [chip] = await (await loader.getHarness(MatChipListboxHarness)).getChips();
      expect(await chip.getText()).toBe('Ordinateur en caterium');
      expect(await chip.isSelected()).toBe(true);
      expect(await grantedChips()).toEqual([]);
      expect(host.model().alternateIds).toEqual(['Recipe_Alternate_Computer_1_C']);
    });

    it('la rend à son état d’avant quand la recherche est décochée', async () => {
      host.model.set({ alternatesEnabled: true, alternateIds: [] });
      host.granted.set([COMPUTER_REF]);
      await fixture.whenStable();

      host.granted.set([]);
      await fixture.whenStable();

      const [chip] = await (await loader.getHarness(MatChipListboxHarness)).getChips();
      expect(await chip.getText()).toBe('Ordinateur en caterium');
      expect(await chip.isSelected()).toBe(false);
      expect(await grantedChips()).toEqual([]);
    });

    it('la montre avec le nom donné par la recherche, même sans la liste des alternatives', async () => {
      host.alternates.set([]);
      host.granted.set([ELECTRO_REF]);
      await fixture.whenStable();

      const [chip] = (await grantedChips()) as MatChipHarness[];
      expect(await chip.getText()).toBe('Barre électromagnétique alternative');
    });

    it('range dans le groupe une alternative accordée qu’on décoche à la main, sans perdre le focus', async () => {
      host.model.set({ alternatesEnabled: true, alternateIds: ['Recipe_Alternate_Computer_1_C'] });
      host.granted.set([COMPUTER_REF]);
      await fixture.whenStable();

      const [chip] = await (await loader.getHarness(MatChipListboxHarness)).getChips();
      await chip.deselect();
      await fixture.whenStable();

      expect(host.model().alternateIds).toEqual([]);
      expect(await chipTexts()).toEqual([]);
      const [granted] = (await grantedChips()) as MatChipHarness[];
      expect(await granted.getText()).toBe('Ordinateur en caterium');
      expect(document.activeElement).not.toBe(document.body);
      expect(element.contains(document.activeElement)).toBe(true);
    });

    it('range dans le groupe une alternative cochée puis décochée avant d’être accordée', async () => {
      host.model.set({ alternatesEnabled: true, alternateIds: ['Recipe_Alternate_Computer_1_C'] });
      await fixture.whenStable();
      host.model.set({ alternatesEnabled: true, alternateIds: [] });
      await fixture.whenStable();

      host.granted.set([COMPUTER_REF]);
      await fixture.whenStable();

      expect(await chipTexts()).toEqual([]);
      expect(await grantedChips()).toHaveLength(1);
    });

    it('switch coupé, montre dans le groupe une alternative accordée cochée à la main, sans la décocher', async () => {
      host.model.set({ alternatesEnabled: false, alternateIds: ['Recipe_Alternate_Computer_1_C'] });
      host.granted.set([COMPUTER_REF]);
      await fixture.whenStable();

      expect(await chipTexts()).toEqual([]);
      expect(await grantedChips()).toHaveLength(1);
      expect(host.model().alternateIds).toEqual(['Recipe_Alternate_Computer_1_C']);

      host.model.update(model => ({ ...model, alternatesEnabled: true }));
      await fixture.whenStable();

      const [chip] = await (await loader.getHarness(MatChipListboxHarness)).getChips();
      expect(await chip.isSelected()).toBe(true);
      expect(await grantedChips()).toEqual([]);
    });
  });
});

describe('foldChips (D-69, D-109)', () => {
  const chips = ['a', 'b', 'x', 'c', 'd', 'e', 'f', 'g'].map(id => ({ id }));
  const counted = (chip: { id: string }) => chip.id !== 'x';

  it('compte la fenêtre sur les seules chips qui y entrent', () => {
    expect(foldChips(chips, new Set(['x']), false, counted, 6).map(chip => chip.id)).toEqual(['a', 'b', 'x', 'c', 'd', 'e', 'f']);
  });

  it('cache une chip hors fenêtre qui n’est pas gardée', () => {
    expect(foldChips(chips, new Set(), false, counted, 6).map(chip => chip.id)).toEqual(['a', 'b', 'c', 'd', 'e', 'f']);
  });

  it('montre tout une fois dépliée', () => {
    expect(foldChips(chips, new Set(), true, counted, 6)).toEqual(chips);
  });
});
