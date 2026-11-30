import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatCheckboxHarness } from '@angular/material/checkbox/testing';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';
import { form } from '@angular/forms/signals';

import { SaveState } from '../../../shared/savegame/save-state';
import { MAM_RESEARCH } from '../../../testing/samples';
import { fakeSaveState } from '../../fake-save-state';
import { MamResearch } from './mam-research';

@Component({
  imports: [MamResearch],
  template: `<app-mam-research [trees]="trees" [selected]="f" [(open)]="open" />`,
})
class Host {
  readonly trees = MAM_RESEARCH;
  readonly model = signal<string[]>([]);
  readonly f = form(this.model);
  readonly open = signal(false);
}

describe('MamResearch', () => {
  let loader: HarnessLoader;
  let element: HTMLElement;
  let host: Host;

  const panel = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.mam-research' }));
  const box = (label: string) => loader.getHarness(MatCheckboxHarness.with({ label }));
  const header = async () => (await (await panel()).getTitle())?.replace(/\s+/g, ' ').trim();
  const text = (node: Element | null | undefined) => node?.textContent?.replace(/\s+/g, ' ').trim();
  const toggles = () => [...element.querySelectorAll<HTMLButtonElement>('.mam-tree-toggle')];
  const toggle = (name: string) => toggles().find(button => button.textContent?.includes(name));
  /** Texte du bouton d'un arbre sans son icône, cachée aux lecteurs d'écran. */
  const label = (button: HTMLButtonElement | undefined) => {
    const copy = button?.cloneNode(true) as HTMLElement | undefined;
    copy?.querySelector('mat-icon')?.remove();
    return text(copy);
  };
  const openTree = async (name: string) => {
    toggle(name)?.click();
    await fixture.whenStable();
  };
  const openAll = async () => {
    await openTree('Soufre');
    await openTree('Mycélium');
  };
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [{ provide: SaveState, useValue: fakeSaveState() }] });
    fixture = TestBed.createComponent(Host);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement;
    host = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('est repliée par défaut, avec la consigne et un groupe nommé par arbre dans l’ordre reçu', async () => {
    expect(await (await panel()).isExpanded()).toBe(false);
    expect(await header()).toBe('Recherches du MAM');
    expect(text(element.querySelector('.mam-hint'))).toBe(
      'Coche chaque recherche faite : une recherche ne coche pas celles qui la précèdent.',
    );
    const groups = [...element.querySelectorAll('[role="group"]')];
    expect(groups.map(group => text(element.querySelector(`[id="${group.getAttribute('aria-labelledby')}"]`)))).toEqual([
      'Soufre',
      'Mycélium',
    ]);
  });

  it('montre une case par recherche, décrite par les recettes qu’elle débloque (D-101)', async () => {
    await openAll();
    const boxes = await loader.getAllHarnesses(MatCheckboxHarness);
    expect(await Promise.all(boxes.map(b => b.getLabelText()))).toEqual(['Turbocarburant', 'Poudre noire', 'Tissu']);

    const input = element.querySelector<HTMLInputElement>('.mam-box input[id]');
    const described = (input?.getAttribute('aria-describedby') ?? '')
      .split(/\s+/)
      .map(id => text(element.querySelector(`[id="${id}"]`)));
    expect(described).toContain('Plastique recyclé, Turbocarburant');
  });

  it('ne décrit pas une recherche dont la seule recette porte son nom', async () => {
    await openTree('Soufre');
    const boxes = [...element.querySelectorAll('.mam-box')];
    const powder = boxes.find(box => text(box) === 'Poudre noire');

    expect(powder?.querySelector('input')?.hasAttribute('aria-describedby')).toBe(false);
    expect(element.querySelector('[id="mam-recipes-Research_Sulfur_1_C"]')).toBeNull();
  });

  it('coche et décoche une recherche dans le champ', async () => {
    await (await panel()).expand();
    await openAll();
    await (await box('Tissu')).check();
    await (await box('Turbocarburant')).check();
    expect(host.model()).toEqual(['Research_Mycelia_2_C', 'Research_Sulfur_TurboFuel_C']);

    await (await box('Tissu')).uncheck();
    expect(host.model()).toEqual(['Research_Sulfur_TurboFuel_C']);
  });

  it('compte les recherches cochées dans l’en-tête', async () => {
    host.model.set(['Research_Sulfur_1_C']);
    expect(await header()).toBe('Recherches du MAM · 1 cochée');

    host.model.set(['Research_Sulfur_1_C', 'Research_Mycelia_2_C']);
    expect(await header()).toBe('Recherches du MAM · 2 cochées');
  });

  it('montre cochées les recherches déjà dans le champ', async () => {
    host.model.set(['Research_Sulfur_1_C']);
    await openAll();

    expect(await (await box('Poudre noire')).isChecked()).toBe(true);
    expect(await (await box('Tissu')).isChecked()).toBe(false);
  });

  it('remonte au parent le dépliage par l’utilisateur', async () => {
    await (await panel()).expand();

    expect(host.open()).toBe(true);
  });

  describe('arbres repliables (D-102)', () => {
    it('replie tous les arbres au départ', async () => {
      expect(toggles().map(button => button.getAttribute('aria-expanded'))).toEqual(['false', 'false']);
      expect(await loader.getAllHarnesses(MatCheckboxHarness)).toEqual([]);
    });

    it('déplie un arbre, et lui seul, puis le replie au second clic', async () => {
      await openTree('Soufre');

      expect(toggle('Soufre')?.getAttribute('aria-expanded')).toBe('true');
      expect(toggle('Mycélium')?.getAttribute('aria-expanded')).toBe('false');
      const boxes = await loader.getAllHarnesses(MatCheckboxHarness);
      expect(await Promise.all(boxes.map(b => b.getLabelText()))).toEqual(['Turbocarburant', 'Poudre noire']);

      await openTree('Soufre');
      expect(toggle('Soufre')?.getAttribute('aria-expanded')).toBe('false');
      expect(await loader.getAllHarnesses(MatCheckboxHarness)).toEqual([]);
    });

    it('relie le bouton d’un arbre à la liste de ses recherches', async () => {
      await openTree('Soufre');

      const list = element.querySelector(`[id="${toggle('Soufre')?.getAttribute('aria-controls')}"]`);
      expect(list?.querySelectorAll('.mam-box').length).toBe(2);
    });

    it('compte sur chaque arbre ses recherches cochées', async () => {
      expect(toggles().map(label)).toEqual(['Soufre', 'Mycélium']);

      host.model.set(['Research_Sulfur_1_C']);
      await fixture.whenStable();
      expect(label(toggle('Soufre'))).toBe('Soufre · 1 cochée');

      host.model.set(['Research_Sulfur_1_C', 'Research_Sulfur_TurboFuel_C', 'Research_Mycelia_2_C']);
      await fixture.whenStable();
      expect(toggles().map(label)).toEqual(['Soufre · 2 cochées', 'Mycélium · 1 cochée']);
    });

    it('garde une case cochée après repli et dépliage de son arbre', async () => {
      await openTree('Mycélium');
      await (await box('Tissu')).check();
      await openTree('Mycélium');
      await openTree('Mycélium');

      expect(await (await box('Tissu')).isChecked()).toBe(true);
    });
  });
});
