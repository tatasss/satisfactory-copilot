import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatSlideToggleHarness } from '@angular/material/slide-toggle/testing';
import { MatChipListboxHarness } from '@angular/material/chips/testing';

import { provideApi } from '../../../api/api.config';
import { ALTERNATES, COMPUTER_PLAN, ITEMS } from '../../../testing/samples';
import { PlannerState } from '../../planner-state';
import { ObjectivePanel } from './objective-panel';

describe('ObjectivePanel', () => {
  let http: HttpTestingController;
  let loader: HarnessLoader;
  let element: HTMLElement;
  let state: PlannerState;

  const stable = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  const itemInput = () => loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
  const rateInput = () => loader.getHarness(MatInputHarness.with({ selector: '.rate-input' }));
  // Clic direct : un harness attendrait la stabilité de l'application, impossible tant qu'un POST est ouvert.
  const calculateButton = () => element.querySelector<HTMLButtonElement>('button.calculate')!;
  const clickCalculate = async () => {
    calculateButton().click();
    await stable();
  };
  const plans = () => http.match({ method: 'POST', url: '/api/plans' });

  const fill = async (itemQuery: string, option: string | undefined, rate: string) => {
    const item = await itemInput();
    await item.enterText(itemQuery);
    if (option) {
      await item.selectOption({ text: option });
    }
    await (await rateInput()).setValue(rate);
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    const fixture = TestBed.createComponent(ObjectivePanel);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    await fixture.whenStable();
  });

  it('filtre les items sans tenir compte des accents ni de la casse', async () => {
    const item = await itemInput();
    await item.enterText('petrole');

    const options = await item.getOptions();
    expect(await Promise.all(options.map(option => option.getText()))).toEqual(['Pétrole brut', 'Résidus de pétrole lourd']);
  });

  it('adapte l’unité du débit à la forme de l’item choisi', async () => {
    expect(element.querySelector('.rate-unit')?.textContent?.trim()).toBe('/min');

    await fill('pétrole b', 'Pétrole brut', '240');

    expect(element.querySelector('.rate-unit')?.textContent?.trim()).toBe('m³/min');
  });

  it('n’envoie rien et explique les champs manquants', async () => {
    await clickCalculate();

    expect(plans()).toEqual([]);
    expect(element.textContent).toContain('Choisis un item à produire.');
    expect(element.textContent).toContain('Indique un débit.');
  });

  it('refuse un item tapé qui n’est pas dans la liste', async () => {
    await fill('Ordinateurr', undefined, '5');
    await clickCalculate();

    expect(plans()).toEqual([]);
    expect(element.textContent).toContain('Choisis un item de la liste.');
  });

  it('refuse un débit hors des bornes du serveur', async () => {
    await fill('ordi', 'Ordinateur', '0');
    await clickCalculate();

    expect(plans()).toEqual([]);
    expect(element.textContent).toContain('Le débit doit être d’au moins 0,000001 /min.');
  });

  it('envoie l’objectif sans alternatives quand le switch est désactivé', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] });
    request.flush(COMPUTER_PLAN);
  });

  it('envoie les alternatives cochées quand le switch est activé', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await (await loader.getHarness(MatSlideToggleHarness)).toggle();
    const chips = await (await loader.getHarness(MatChipListboxHarness)).getChips({ text: 'Ordinateur en caterium' });
    await chips[0].select();
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body).toEqual({
      targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }],
      alternateRecipeIds: ['Recipe_Alternate_Computer_1_C'],
    });
    request.flush(COMPUTER_PLAN);
  });

  it('affiche « Calcul… » pendant le calcul sans désactiver le bouton', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();

    expect(calculateButton().textContent).toContain('Calcul…');
    expect(calculateButton().disabled).toBe(false);
    plans()[0].flush(COMPUTER_PLAN);
  });

  it('affiche sous le débit l’erreur de champ renvoyée par le serveur', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();
    plans()[0].flush(
      {
        type: '/problems/invalid-request',
        status: 400,
        detail: 'Requête invalide.',
        errors: [{ field: 'targets[0].ratePerMinute', message: 'débit trop élevé pour ce palier' }],
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await stable();

    expect(element.querySelector('.rate-field mat-error')?.textContent).toContain('débit trop élevé pour ce palier');
  });

  it('affiche sous l’item l’erreur de champ renvoyée par le serveur', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();
    plans()[0].flush(
      {
        type: '/problems/invalid-request',
        status: 400,
        detail: 'Requête invalide.',
        errors: [{ field: 'targets[0].itemId', message: 'item non productible' }],
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await stable();

    expect(element.querySelector('.item-field mat-error')?.textContent).toContain('item non productible');
  });

  it('réinitialise le formulaire et efface le plan', async () => {
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();
    plans()[0].flush(COMPUTER_PLAN);
    await stable();

    await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();

    expect(await (await itemInput()).getValue()).toBe('');
    expect(await (await rateInput()).getValue()).toBe('');
    expect(state.displayedPlan()).toBeUndefined();
  });

  it('affiche la ligne « Ressources limitées » désactivée avec un badge Bientôt', () => {
    expect(element.querySelector('.limited-resources')?.textContent).toContain('Bientôt');
  });
});
