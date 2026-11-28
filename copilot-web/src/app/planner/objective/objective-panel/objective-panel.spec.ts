import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatSlideToggleHarness } from '@angular/material/slide-toggle/testing';
import { MatChipListboxHarness } from '@angular/material/chips/testing';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';

import { provideApi } from '../../../api/api.config';
import { ALTERNATES, COMPUTER_PLAN, ITEMS, RESOURCES } from '../../../testing/samples';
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
    http.expectOne('/api/resources').flush(RESOURCES);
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
    expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }], mode: 'FIXED' });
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
      mode: 'FIXED',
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

  describe('mode (D-76)', () => {
    const toggle = (text: string) => loader.getHarness(MatButtonToggleHarness.with({ text }));
    const rateLabel = () => element.querySelector('.rate-field mat-label')?.textContent?.trim();

    it('s’ouvre en débit fixe', async () => {
      expect(await (await toggle('Débit fixe')).isChecked()).toBe(true);
      expect(rateLabel()).toBe('Débit voulu');
    });

    it('parle de proportion, sans unité, en mode Maximiser', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await (await toggle('Maximiser')).check();

      expect(state.mode()).toBe('MAXIMISE');
      expect(rateLabel()).toBe('Proportion');
      expect(element.querySelector('.rate-unit')).toBeNull();
      expect(await (await rateInput()).getValue()).toBe('2');
    });

    it('envoie le mode Maximiser avec les proportions saisies', async () => {
      await (await toggle('Maximiser')).check();
      await fill('ordi', 'Ordinateur', '2');
      await clickCalculate();

      const [request] = plans();
      expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 2 }], mode: 'MAXIMISE' });
      request.flush(COMPUTER_PLAN);
    });

    it('relance le calcul quand le mode change après un premier plan', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await clickCalculate();
      plans()[0].flush(COMPUTER_PLAN);
      await stable();

      element.querySelectorAll<HTMLButtonElement>('.mode-toggle button')[1].click();
      await stable();

      const [request] = plans();
      expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 2 }], mode: 'MAXIMISE' });
      request.flush(COMPUTER_PLAN);
    });

    it('explique une proportion manquante en mode Maximiser', async () => {
      await (await toggle('Maximiser')).check();
      await clickCalculate();

      expect(element.textContent).toContain('Indique une proportion.');
    });
  });

  describe('Mes ressources (D-77)', () => {
    const NARROW_SPACE = String.fromCharCode(0x202f);
    const resources = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.resources' }));
    const limitInputs = () => loader.getAllHarnesses(MatInputHarness.with({ selector: '.limit-input' }));
    const setLimit = async (index: number, value: string) => {
      await (await limitInputs())[index].setValue(value);
    };
    const header = async () => (await (await resources()).getTitle())?.replace(/\s+/g, ' ').trim();

    it('est repliée par défaut, avec une ligne par ressource dans l’ordre reçu', async () => {
      expect(await (await resources()).isExpanded()).toBe(false);
      expect(await header()).toBe('Mes ressources');
      const names = [...element.querySelectorAll('.limit-row .limit-name')].map(node => node.textContent?.trim());
      expect(names).toEqual(['Minerai de cuivre', 'Pétrole brut']);
    });

    it('affiche en grisé le maximum de la carte et l’unité de chaque ressource', async () => {
      const inputs = await limitInputs();

      expect(await inputs[0].getPlaceholder()).toBe(`36${NARROW_SPACE}900`);
      expect(await inputs[1].getPlaceholder()).toBe(`12${NARROW_SPACE}600`);
      const units = [...element.querySelectorAll('.limit-row .limit-unit')].map(node => node.textContent?.trim());
      expect(units).toEqual(['/min', 'm³/min']);
    });

    it('compte les plafonds saisis dans l’en-tête', async () => {
      await (await resources()).expand();
      await setLimit(0, '0');
      expect(await header()).toBe('Mes ressources · 1 plafond');

      await setLimit(1, '300');
      expect(await header()).toBe('Mes ressources · 2 plafonds');
    });

    it('n’envoie que les plafonds remplis', async () => {
      await (await resources()).expand();
      await setLimit(1, '300');
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();

      const [request] = plans();
      expect(request.request.body).toEqual({
        targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }],
        mode: 'FIXED',
        resourceLimits: [{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 300 }],
      });
      request.flush(COMPUTER_PLAN);
    });

    it('traite un plafond effacé comme vide', async () => {
      await (await resources()).expand();
      await setLimit(1, '300');
      await setLimit(1, '');
      expect(await header()).toBe('Mes ressources');
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();

      const [request] = plans();
      expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }], mode: 'FIXED' });
      request.flush(COMPUTER_PLAN);
    });

    it('rouvre la section à chaque erreur de plafond renvoyée par le serveur', async () => {
      const refuse = async () => {
        await clickCalculate();
        plans()[0].flush({
          type: '/problems/invalid-request',
          status: 400,
          detail: 'Requête invalide.',
          errors: [{ field: 'resourceLimits[0].ratePerMinute', message: 'plafond refusé' }],
        }, { status: 400, statusText: 'Bad Request' });
        await stable();
      };
      await (await resources()).expand();
      await setLimit(1, '300');
      await fill('ordi', 'Ordinateur', '5');
      await refuse();
      await (await resources()).collapse();
      await setLimit(1, '400');

      await refuse();

      expect(await (await resources()).isExpanded()).toBe(true);
    });

    it('refuse un plafond négatif', async () => {
      await (await resources()).expand();
      await setLimit(0, '-1');
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();

      expect(plans()).toEqual([]);
      expect(element.querySelector('.limit-row mat-error')?.textContent).toContain(
        `Le plafond doit être compris entre 0 et 1${NARROW_SPACE}000${NARROW_SPACE}000 /min.`,
      );
    });

    it('refuse un plafond au-delà de 1e6 et déplie la section pour le montrer', async () => {
      await setLimit(1, '1000001');
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();

      expect(plans()).toEqual([]);
      expect(await (await resources()).isExpanded()).toBe(true);
      expect(element.querySelectorAll('.limit-row')[1].querySelector('mat-error')?.textContent).toContain(
        `Le plafond doit être compris entre 0 et 1${NARROW_SPACE}000${NARROW_SPACE}000 m³/min.`,
      );
    });

    it('affiche sous la bonne ligne l’erreur de plafond renvoyée par le serveur', async () => {
      await (await resources()).expand();
      await setLimit(1, '300');
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();
      plans()[0].flush(
        {
          type: '/problems/invalid-request',
          status: 400,
          detail: 'Requête invalide.',
          errors: [{ field: 'resourceLimits[0].ratePerMinute', message: 'plafond refusé' }],
        },
        { status: 400, statusText: 'Bad Request' },
      );
      await stable();

      const rows = element.querySelectorAll('.limit-row');
      expect(rows[0].querySelector('mat-error')).toBeNull();
      expect(rows[1].querySelector('mat-error')?.textContent).toContain('plafond refusé');
    });

    it('vide les plafonds à la réinitialisation', async () => {
      await (await resources()).expand();
      await setLimit(1, '300');

      await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();

      expect(await (await limitInputs())[1].getValue()).toBe('');
      expect(await header()).toBe('Mes ressources');
    });
  });
});
