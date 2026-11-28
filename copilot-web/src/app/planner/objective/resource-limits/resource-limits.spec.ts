import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { form } from '@angular/forms/signals';

import type { ResourceDto } from '../../../api/generated';
import { RESOURCES } from '../../../testing/samples';
import { type LimitRow, ResourceLimits } from './resource-limits';

@Component({
  imports: [ResourceLimits],
  template: `<app-resource-limits [limits]="f" [resources]="resources()" [(open)]="open" />`,
})
class Host {
  readonly resources = signal<ResourceDto[]>(RESOURCES);
  readonly model = signal<LimitRow[]>(RESOURCES.map(resource => ({ itemId: resource.item.id, rate: NaN })));
  readonly f = form(this.model);
  readonly open = signal(false);
}

describe('ResourceLimits', () => {
  const NARROW_SPACE = String.fromCharCode(0x202f);
  let loader: HarnessLoader;
  let element: HTMLElement;
  let host: Host;

  const panel = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.resources' }));
  const inputs = () => loader.getAllHarnesses(MatInputHarness.with({ selector: '.limit-input' }));
  const header = async () => (await (await panel()).getTitle())?.replace(/\s+/g, ' ').trim();

  beforeEach(async () => {
    const fixture = TestBed.createComponent(Host);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement;
    host = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('est repliée par défaut, avec une ligne par ressource dans l’ordre reçu', async () => {
    expect(await (await panel()).isExpanded()).toBe(false);
    expect(await header()).toBe('Mes ressources');
    const names = [...element.querySelectorAll('.limit-row .limit-name')].map(node => node.textContent?.trim());
    expect(names).toEqual(['Minerai de cuivre', 'Pétrole brut']);
  });

  it('affiche en grisé le maximum de la carte et l’unité de chaque ressource', async () => {
    const [copper, oil] = await inputs();

    expect(await copper.getPlaceholder()).toBe(`36${NARROW_SPACE}900`);
    expect(await oil.getPlaceholder()).toBe(`12${NARROW_SPACE}600`);
    const units = [...element.querySelectorAll('.limit-row .limit-unit')].map(node => node.textContent?.trim());
    expect(units).toEqual(['/min', 'm³/min']);
  });

  it('annonce aux lecteurs d’écran la consigne et le maximum de la carte de chaque champ (D-83)', async () => {
    const field = element.querySelectorAll<HTMLInputElement>('.limit-input')[1];
    const described = (field.getAttribute('aria-describedby') ?? '')
      .split(/\s+/)
      .map(id => element.querySelector(`[id="${id}"]`)?.textContent?.replace(/[ \n]+/g, ' ').trim());

    expect(described).toContain('Vide : le maximum de la carte. 0 : je n’ai pas cette ressource.');
    expect(described).toContain(`Maximum de la carte : 12${NARROW_SPACE}600 m³/min`);
  });

  it('compte les plafonds saisis dans l’en-tête', async () => {
    await (await panel()).expand();
    await (await inputs())[0].setValue('0');
    expect(await header()).toBe('Mes ressources · 1 plafond');

    await (await inputs())[1].setValue('300');
    expect(await header()).toBe('Mes ressources · 2 plafonds');
  });

  it('remonte au parent le dépliage par l’utilisateur', async () => {
    await (await panel()).expand();

    expect(host.open()).toBe(true);
  });
});
