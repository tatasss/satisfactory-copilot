import { TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatSlideToggleHarness } from '@angular/material/slide-toggle/testing';
import { MatChipListboxHarness, MatChipSetHarness } from '@angular/material/chips/testing';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';
import { MatCheckboxHarness } from '@angular/material/checkbox/testing';

import { provideApi } from '../../../api/api.config';
import { SaveState } from '../../../shared/savegame/save-state';
import { ALTERNATES, COMPUTER_PLAN, ITEMS, MAM_RESEARCH, RESOURCES, TWIN_A, TWIN_B } from '../../../testing/samples';
import { type FakeSaveState, PROGRESS, fakeSaveState, reportWith } from '../../fake-save-state';
import { PlannerState } from '../../planner-state';
import { ObjectivePanel } from './objective-panel';

describe('ObjectivePanel', () => {
  let http: HttpTestingController;
  let loader: HarnessLoader;
  let element: HTMLElement;
  let state: PlannerState;
  let panel: ObjectivePanel;
  let save: FakeSaveState;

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
    save = fakeSaveState();
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: save }],
    });
    http = TestBed.inject(HttpTestingController);
    state = TestBed.inject(PlannerState);
    const fixture = TestBed.createComponent(ObjectivePanel);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement;
    panel =fixture.componentInstance;
    fixture.detectChanges();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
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

  it('affiche le nom de l’item choisi dans la liste et envoie son id', async () => {
    await fill('ordi', 'Ordinateur', '5');

    expect(await (await itemInput()).getValue()).toBe('Ordinateur');
    await clickCalculate();
    const [request] = plans();
    expect(request.request.body.targets).toEqual([{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }]);
    request.flush(COMPUTER_PLAN);
  });

  it('retrouve par son nom, sans accents ni casse, l’item tapé sans être choisi dans la liste (D-105)', async () => {
    await fill('PETROLE BRUT', undefined, '240');
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body.targets).toEqual([{ itemId: 'Desc_LiquidOil_C', ratePerMinute: 240 }]);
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

  it('laisse renvoyer la même valeur que le serveur vient de refuser, et remet l’erreur s’il la refuse encore (D-106)', async () => {
    const refuse = async (request: TestRequest) => {
      request.flush(
        {
          type: '/problems/invalid-request',
          status: 400,
          detail: 'Requête invalide.',
          errors: [{ field: 'targets[0].ratePerMinute', message: 'débit trop élevé pour ce palier' }],
        },
        { status: 400, statusText: 'Bad Request' },
      );
      await stable();
    };
    await fill('ordi', 'Ordinateur', '5');
    await clickCalculate();
    await refuse(plans()[0]);
    expect(element.querySelector('.rate-field mat-error')?.textContent).toContain('débit trop élevé pour ce palier');

    await clickCalculate();
    const resent = plans();
    expect(resent).toHaveLength(1);
    expect(resent[0].request.body.targets).toEqual([{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }]);
    await refuse(resent[0]);
    expect(element.querySelector('.rate-field mat-error')?.textContent).toContain('débit trop élevé pour ce palier');
  });

  it('laisse renvoyer l’item que le serveur vient de refuser (D-106)', async () => {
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

    await clickCalculate();

    expect(plans()).toHaveLength(1);
  });

  it('garde l’erreur du serveur quand une autre erreur bloque l’envoi, puis renvoie la même valeur (D-108)', async () => {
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

    await (await itemInput()).clear();
    await clickCalculate();

    expect(plans()).toEqual([]);
    expect(element.querySelector('.item-field mat-error')?.textContent).toContain('Choisis un item à produire.');
    expect(element.querySelector('.rate-field mat-error')?.textContent).toContain('débit trop élevé pour ce palier');

    const item = await itemInput();
    await item.enterText('ordi');
    await item.selectOption({ text: 'Ordinateur' });
    await clickCalculate();

    const resent = plans();
    expect(resent).toHaveLength(1);
    expect(resent[0].request.body.targets).toEqual([{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }]);
    resent[0].flush(COMPUTER_PLAN);
  });

  describe('restauration d’un instantané (D-103, D-108)', () => {
    const SAVED = {
      item: 'Desc_Computer_C',
      rate: 5,
      alternatesEnabled: false,
      alternateIds: [],
      limits: [],
      mamResearchIds: [],
    };

    it('remplit le formulaire et recalcule', async () => {
      expect(panel.restore(SAVED, 'FIXED')).toBe('restored');
      await stable();

      const [request] = plans();
      expect(request.request.body.targets).toEqual([{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }]);
      request.flush(COMPUTER_PLAN);
    });

    it('reprend la progression importée d’un instantané, sans les recherches du MAM, et recalcule avec', async () => {
      const importedForm = { ...SAVED, schematicIds: ['Schematic_1-1_C', 'Research_Sulfur_1_C'] };

      expect(panel.restore(importedForm, 'FIXED')).toBe('restored');
      await stable();

      const [request] = plans();
      expect(request.request.body.schematicIds).toEqual(['Schematic_1-1_C', 'Research_Sulfur_1_C']);
      expect(request.request.body.mamResearchIds).toBeUndefined();
      expect(element.querySelector('.summary-text')?.textContent?.trim()).toBe('Progression importée d’une sauvegarde.');
      expect(panel.snapshot().schematicIds).toEqual(['Schematic_1-1_C', 'Research_Sulfur_1_C']);
      request.flush(COMPUTER_PLAN);
    });

    it('reconstruit le résumé complet quand le relevé de la sauvegarde correspond aux schematics de l’instantané (O2)', async () => {
      save.fileName.set('partie.sav');
      save.report.set(reportWith(PROGRESS));
      const importedForm = { ...SAVED, schematicIds: PROGRESS.schematicIds };

      expect(panel.restore(importedForm, 'FIXED')).toBe('restored');
      await stable();

      expect(element.querySelector('.summary-text')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'Progression de « partie.sav » : palier 5 (2 jalons sur 4), 58 recherches du MAM',
      );
      plans()[0].flush(COMPUTER_PLAN);
    });

    it('garde le résumé réduit quand le relevé de la sauvegarde est celui d’une autre progression (O2)', async () => {
      save.report.set(reportWith(PROGRESS));

      expect(panel.restore({ ...SAVED, schematicIds: ['Schematic_1-1_C'] }, 'FIXED')).toBe('restored');
      await stable();

      expect(element.querySelector('.summary-text')?.textContent?.trim()).toBe('Progression importée d’une sauvegarde.');
      plans()[0].flush(COMPUTER_PLAN);
    });

    it('remplit le formulaire d’un brouillon sans calculer, avec le résumé de la progression importée', async () => {
      const importedFrom = { fileName: 'partie.sav', progress: PROGRESS };
      const draft = { ...SAVED, rate: NaN, schematicIds: PROGRESS.schematicIds };

      expect(panel.restoreDraft(draft, 'MAXIMISE', importedFrom)).toBe('restored');
      await stable();

      expect(plans()).toEqual([]);
      expect(state.mode()).toBe('MAXIMISE');
      expect(panel.draft().importedFrom).toEqual(importedFrom);
      expect(panel.draft().form.schematicIds).toEqual(PROGRESS.schematicIds);
      expect(element.querySelector('.summary-text')?.textContent?.replace(/\s+/g, ' ').trim()).toContain('« partie.sav »');
    });

    it('reprend un instantané d’avant l’import, sans le champ schematicIds, comme une saisie à la main', async () => {
      expect(panel.restore({ ...SAVED, mamResearchIds: ['Research_Sulfur_1_C'] }, 'FIXED')).toBe('restored');
      await stable();

      const [request] = plans();
      expect(request.request.body.schematicIds).toBeUndefined();
      expect(request.request.body.mamResearchIds).toEqual(['Research_Sulfur_1_C']);
      expect(panel.snapshot().schematicIds).toBeNull();
      request.flush(COMPUTER_PLAN);
    });

    it('reprend un instantané dont schematicIds vaut null comme une saisie à la main', async () => {
      expect(panel.restore({ ...SAVED, schematicIds: null }, 'FIXED')).toBe('restored');
      await stable();

      const [request] = plans();
      expect(request.request.body.schematicIds).toBeUndefined();
      request.flush(COMPUTER_PLAN);
    });

    it('refuse un instantané dont schematicIds n’est ni null ni une liste de textes', async () => {
      expect(panel.restore({ ...SAVED, schematicIds: 'Schematic_1-1_C' }, 'FIXED')).toBe('invalid');
      expect(panel.restore({ ...SAVED, schematicIds: [1, 2] }, 'FIXED')).toBe('invalid');
      await stable();

      expect(plans()).toEqual([]);
    });

    it('ne restaure rien après un changement de mode, qui compte comme une saisie', async () => {
      panel.changeMode('MAXIMISE');

      expect(panel.restore(SAVED, 'FIXED')).toBe('kept');
      await stable();
      expect(state.mode()).toBe('MAXIMISE');
      expect(plans()).toEqual([]);
      expect(await (await itemInput()).getValue()).toBe('');
    });

    it('restaure de nouveau après Réinitialiser', async () => {
      panel.changeMode('MAXIMISE');
      await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();

      expect(panel.restore(SAVED, 'FIXED')).toBe('restored');
      await stable();
      plans()[0].flush(COMPUTER_PLAN);
    });

    it('refuse un instantané mal formé sans toucher au formulaire', async () => {
      expect(panel.restore({ ...SAVED, item: 42 }, 'MAXIMISE')).toBe('invalid');
      await stable();
      expect(state.mode()).toBe('FIXED');
      expect(plans()).toEqual([]);
      expect(await (await itemInput()).getValue()).toBe('');
    });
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

  describe('mode (D-76, D-80, D-81)', () => {
    const toggle = (text: string) => loader.getHarness(MatButtonToggleHarness.with({ text }));
    const rateLabel = () => element.querySelector('.rate-field mat-label')?.textContent?.trim();
    const clickMode = async (index: number) => {
      element.querySelectorAll<HTMLButtonElement>('.mode-toggle button')[index].click();
      await stable();
    };
    const fillItem = async (query: string, option: string) => {
      const item = await itemInput();
      await item.enterText(query);
      await item.selectOption({ text: option });
    };

    it('s’ouvre en débit fixe', async () => {
      expect(await (await toggle('Débit fixe')).isChecked()).toBe(true);
      expect(rateLabel()).toBe('Débit voulu');
    });

    it('masque le débit en Maximiser et le retrouve en revenant en débit fixe', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await (await toggle('Maximiser')).check();

      expect(state.mode()).toBe('MAXIMISE');
      expect(element.querySelector('.rate-field')).toBeNull();

      await (await toggle('Débit fixe')).check();
      expect(await (await rateInput()).getValue()).toBe('2');
    });

    it('envoie une proportion de 1 en Maximiser, sans demander de nombre', async () => {
      await (await toggle('Maximiser')).check();
      await fillItem('ordi', 'Ordinateur');
      await clickCalculate();

      const [request] = plans();
      expect(request.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 1 }], mode: 'MAXIMISE' });
      request.flush(COMPUTER_PLAN);
    });

    it('change de mode sans calculer ni signaler d’erreur tant qu’aucun plan n’a été demandé', async () => {
      await clickMode(1);

      expect(state.mode()).toBe('MAXIMISE');
      expect(plans()).toEqual([]);
      expect(element.querySelector('mat-error')).toBeNull();
    });

    it('recalcule depuis le formulaire, avec ses modifications, quand le mode change après un plan', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await clickCalculate();
      plans()[0].flush(COMPUTER_PLAN);
      await stable();
      await (await rateInput()).setValue('3');

      await clickMode(1);
      const [maximised] = plans();
      expect(maximised.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 1 }], mode: 'MAXIMISE' });
      maximised.flush(COMPUTER_PLAN);
      await stable();

      await clickMode(0);
      const [fixed] = plans();
      expect(fixed.request.body).toEqual({ targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 3 }], mode: 'FIXED' });
      fixed.flush(COMPUTER_PLAN);
    });

    it('ne recalcule pas quand on reclique sur le mode déjà choisi', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await clickCalculate();
      plans()[0].flush(COMPUTER_PLAN);
      await stable();

      await clickMode(0);

      expect(plans()).toEqual([]);
    });

    it('change de mode sans calculer et montre les erreurs quand le formulaire est invalide', async () => {
      await fill('ordi', 'Ordinateur', '2');
      await clickCalculate();
      plans()[0].flush(COMPUTER_PLAN);
      await stable();
      await (await itemInput()).clear();

      await clickMode(1);

      expect(state.mode()).toBe('MAXIMISE');
      expect(plans()).toEqual([]);
      expect(element.textContent).toContain('Choisis un item à produire.');
    });
  });

  describe('Mes ressources (D-77) dans le formulaire', () => {
    const NARROW_SPACE = String.fromCharCode(0x202f);
    const resources = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.resources' }));
    const limitInputs = () => loader.getAllHarnesses(MatInputHarness.with({ selector: '.limit-input' }));
    const setLimit = async (index: number, value: string) => {
      await (await limitInputs())[index].setValue(value);
    };
    const header = async () => (await (await resources()).getTitle())?.replace(/\s+/g, ' ').trim();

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

    it('garde l’erreur du serveur sur un plafond et déplie sa section quand une autre erreur bloque l’envoi (D-108)', async () => {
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
      await (await resources()).collapse();

      await (await itemInput()).clear();
      await clickCalculate();

      expect(plans()).toEqual([]);
      expect(await (await resources()).isExpanded()).toBe(true);
      expect(element.querySelector('.limit-row mat-error')?.textContent).toContain('plafond refusé');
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

  describe('recherches du MAM (D-99, D-100)', () => {
    const research = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.mam-research' }));
    const box = (label: string) => loader.getHarness(MatCheckboxHarness.with({ label }));
    /** Déplie la section, puis l'arbre qui porte ce nom (D-102). */
    const openTree = async (name: string) => {
      await (await research()).expand();
      [...element.querySelectorAll<HTMLButtonElement>('.mam-tree-toggle')]
        .find(button => button.textContent?.includes(name))
        ?.click();
      await stable();
    };

    it('envoie les recherches cochées, et rien quand aucune ne l’est', async () => {
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();
      const [first] = plans();
      expect(first.request.body.mamResearchIds).toBeUndefined();
      first.flush(COMPUTER_PLAN);
      await stable();

      await openTree('Soufre');
      await (await box('Poudre noire')).check();
      await clickCalculate();

      const [second] = plans();
      expect(second.request.body.mamResearchIds).toEqual(['Research_Sulfur_1_C']);
      second.flush(COMPUTER_PLAN);
    });

    it('garde les recherches cochées quand le mode change', async () => {
      await fill('ordi', 'Ordinateur', '5');
      await openTree('Mycélium');
      await (await box('Tissu')).check();
      await clickCalculate();
      plans()[0].flush(COMPUTER_PLAN);
      await stable();

      // Clic direct, comme pour Calculer : le harness attendrait la fin du POST ouvert par le changement de mode.
      element.querySelectorAll<HTMLButtonElement>('.mode-toggle button')[1].click();
      await stable();

      const [request] = plans();
      expect(request.request.body.mamResearchIds).toEqual(['Research_Mycelia_2_C']);
      request.flush(COMPUTER_PLAN);
    });

    it('vide et replie la section à la réinitialisation', async () => {
      await openTree('Mycélium');
      await (await box('Tissu')).check();

      await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();

      expect(await (await research()).isExpanded()).toBe(false);
      expect(await (await box('Tissu')).isChecked()).toBe(false);
    });

    it('montre à part l’alternative qu’une recherche cochée accorde, sans l’envoyer parmi les alternatives', async () => {
      await fill('plast', 'Plastique', '10');
      await (await loader.getHarness(MatSlideToggleHarness)).toggle();
      await openTree('Soufre');
      await (await box('Turbocarburant')).check();

      const granted = await loader.getHarness(MatChipSetHarness.with({ selector: '.granted-chips' }));
      const [chip] = await granted.getChips();
      expect(await chip.getText()).toBe('Plastique recyclé');
      expect(await (await chip.host()).hasClass('mat-mdc-chip-highlighted')).toBe(true);

      await clickCalculate();
      const [request] = plans();
      // Switch activé : les alternatives partent, et l'alternative accordée n'y est pas.
      expect(request.request.body.alternateRecipeIds).toEqual([]);
      expect(request.request.body.mamResearchIds).toEqual(['Research_Sulfur_TurboFuel_C']);
      request.flush(COMPUTER_PLAN);
    });
  });

  describe('import de la progression d’une sauvegarde (D-122)', () => {
    const research = () => loader.getHarness(MatExpansionPanelHarness.with({ selector: '.mam-research' }));
    const importButton = () => element.querySelector<HTMLButtonElement>('.import-button')!;
    const picker = () => element.querySelector<HTMLInputElement>('input[type="file"]')!;
    const text = (selector: string) => element.querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
    const summary = () => text('.summary-text');
    const manualButton = () => element.querySelector<HTMLButtonElement>('.manual-button');
    /** Texte d'un bouton sans son icône, cachée aux lecteurs d'écran. */
    const label = (button: HTMLElement) => {
      const copy = button.cloneNode(true) as HTMLElement;
      copy.querySelector('mat-icon')?.remove();
      return copy.textContent?.replace(/\s+/g, ' ').trim();
    };
    const otherButton = () => element.querySelector<HTMLButtonElement>('.other-button');
    const box = (label: string) => loader.getHarness(MatCheckboxHarness.with({ label }));
    const openMam = async () => {
      await (await research()).expand();
      await stable();
    };
    const openTree = async (name: string) => {
      [...element.querySelectorAll<HTMLButtonElement>('.mam-tree-toggle')]
        .find(button => button.textContent?.includes(name))
        ?.click();
      await stable();
    };
    const clickImport = async () => {
      importButton().click();
      await stable();
    };
    /** Le joueur choisit ce fichier dans le sélecteur ouvert par le bouton. */
    const chooseFile = async (files: File[]) => {
      Object.defineProperty(picker(), 'files', { configurable: true, value: files });
      picker().dispatchEvent(new Event('change'));
      await stable();
    };
    const SAVE_FILE = new File(['sav'], 'partie.sav');
    const SUMMARY = 'Progression de « partie.sav » : palier 5 (2 jalons sur 4), 58 recherches du MAM';
    const sentPlan = async () => {
      await fill('ordi', 'Ordinateur', '5');
      await clickCalculate();
      return plans()[0];
    };
    const slideToggle = () => loader.getHarness(MatSlideToggleHarness);
    const chip = async (name: string) =>
      (await (await loader.getHarness(MatChipListboxHarness)).getChips({ text: name }))[0];
    const trees = () => element.querySelectorAll('.mam-tree').length;

    beforeEach(async () => {
      save.fileName.set('partie.sav');
      await openMam();
    });

    describe('avec un relevé déjà lu', () => {
      beforeEach(async () => {
        save.phase.set('ready');
        save.report.set(reportWith(PROGRESS));
        await stable();
      });

      it('importe tout de suite, sans ouvrir le sélecteur ni relire le fichier', async () => {
        const open = vi.spyOn(picker(), 'click');

        await clickImport();

        expect(open).not.toHaveBeenCalled();
        expect(save.read).not.toHaveBeenCalled();
        expect(summary()).toBe(SUMMARY);
      });

      it('nomme le fichier du relevé sur le bouton d’import et propose une autre sauvegarde (M4)', () => {
        expect(label(importButton())).toBe('Importer « partie.sav »');
        expect(label(otherButton()!)).toBe('Autre sauvegarde…');
      });

      it('ouvre le sélecteur avec « Autre sauvegarde… » même quand un relevé existe (M4)', async () => {
        const open = vi.spyOn(picker(), 'click');

        otherButton()!.click();
        await stable();

        expect(open).toHaveBeenCalledOnce();
        expect(summary()).toBeUndefined();
      });

      it('lit l’autre fichier choisi sans que les boutons disparaissent pendant la lecture', async () => {
        otherButton()!.focus();
        otherButton()!.click();
        await chooseFile([SAVE_FILE]);

        expect(save.read).toHaveBeenCalledOnce();
        expect(otherButton()).not.toBeNull();
        expect(otherButton()!.getAttribute('aria-disabled')).toBe('true');
        expect(document.activeElement).toBe(otherButton());
      });

      it('rend le focus au bouton d’import après « Saisir à la main » (M1)', async () => {
        await clickImport();

        manualButton()!.click();
        await stable();

        expect(document.activeElement).toBe(importButton());
      });

      it('envoie les schematics importés, sans les recherches du MAM cochées avant', async () => {
        await openTree('Mycélium');
        await (await box('Tissu')).check();

        await clickImport();
        const request = await sentPlan();

        expect(request.request.body).toEqual({
          targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }],
          mode: 'FIXED',
          schematicIds: PROGRESS.schematicIds,
          alternateRecipeIds: ['Recipe_Alternate_Computer_1_C'],
        });
        request.flush(COMPUTER_PLAN);
      });

      it('active le switch et ajoute les alternatives du disque dur sans décocher celles déjà cochées', async () => {
        await fill('plast', 'Plastique', '10');
        await (await slideToggle()).toggle();
        await (await chip('Plastique recyclé')).select();
        await (await slideToggle()).toggle();
        expect(await (await slideToggle()).isChecked()).toBe(false);

        await clickImport();

        expect(await (await slideToggle()).isChecked()).toBe(true);
        await clickCalculate();
        const [request] = plans();
        expect(request.request.body.alternateRecipeIds).toEqual([
          'Recipe_Alternate_RecycledPlastic_C',
          'Recipe_Alternate_Computer_1_C',
        ]);
        request.flush(COMPUTER_PLAN);
      });

      it('n’ajoute pas deux fois une alternative déjà cochée', async () => {
        await fill('ordi', 'Ordinateur', '5');
        await (await slideToggle()).toggle();
        await (await chip('Ordinateur en caterium')).select();

        await clickImport();
        await clickCalculate();

        const [request] = plans();
        expect(request.request.body.alternateRecipeIds).toEqual(['Recipe_Alternate_Computer_1_C']);
        request.flush(COMPUTER_PLAN);
      });

      it('laisse décocher une alternative importée', async () => {
        await clickImport();
        await fill('ordi', 'Ordinateur', '5');
        const caterium = await chip('Ordinateur en caterium');
        expect(await caterium.isSelected()).toBe(true);

        await caterium.deselect();
        await clickCalculate();

        const [request] = plans();
        expect(request.request.body.alternateRecipeIds).toEqual([]);
        expect(request.request.body.schematicIds).toEqual(PROGRESS.schematicIds);
        request.flush(COMPUTER_PLAN);
      });

      it('remplace les cases par le résumé, et titre la section en conséquence', async () => {
        expect(trees()).toBe(2);

        await clickImport();

        expect(trees()).toBe(0);
        expect(manualButton()?.textContent?.trim()).toBe('Saisir à la main');
        expect((await (await research()).getTitle())?.replace(/\s+/g, ' ').trim()).toBe('Recherches du MAM · importées');
      });

      it('résume la progression sans palier quand aucun jalon n’est acheté', async () => {
        save.report.set(
          reportWith({ ...PROGRESS, highestTier: null, milestonesBought: 0, mamResearchCount: 1, alternateRecipeIds: [] }),
        );

        await clickImport();

        expect(summary()).toBe('Progression de « partie.sav » : 1 recherche du MAM');
      });

      it('garde le résumé de la progression importée quand un autre fichier est lu ailleurs', async () => {
        await clickImport();

        save.fileName.set('autre.sav');
        save.report.set(reportWith({ ...PROGRESS, highestTier: 1 }));
        await stable();

        expect(summary()).toBe(SUMMARY);
      });

      it('rend les cases vides avec « Saisir à la main », et n’envoie plus de schematics', async () => {
        await clickImport();

        manualButton()!.click();
        await stable();

        expect(summary()).toBeUndefined();
        expect(trees()).toBe(2);
        const request = await sentPlan();
        expect(request.request.body.schematicIds).toBeUndefined();
        expect(request.request.body.mamResearchIds).toBeUndefined();
        request.flush(COMPUTER_PLAN);
      });

      it('revient à la saisie à la main à la réinitialisation', async () => {
        await clickImport();

        await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();
        await openMam();

        expect(summary()).toBeUndefined();
        expect(trees()).toBe(2);
        const request = await sentPlan();
        expect(request.request.body.schematicIds).toBeUndefined();
        request.flush(COMPUTER_PLAN);
      });

      it('garde l’erreur du serveur sur schematicIds pour le bandeau du plan, sans champ à son nom', async () => {
        await clickImport();
        const request = await sentPlan();

        request.flush(
          {
            type: '/problems/invalid-request',
            title: 'Requête invalide',
            status: 400,
            detail: 'Requête invalide.',
            errors: [{ field: 'schematicIds', message: 'ne peut pas accompagner tier' }],
          },
          { status: 400, statusText: 'Bad Request' },
        );
        await stable();

        expect(state.fieldErrors()['schematicIds']).toBe('ne peut pas accompagner tier');
        expect(element.querySelector('.mat-form-field-invalid')).toBeNull();
      });
    });

    describe('sans relevé', () => {
      it('ouvre le sélecteur de fichier, lit le fichier choisi, et n’importe pas encore', async () => {
        const open = vi.spyOn(picker(), 'click');

        await clickImport();
        expect(open).toHaveBeenCalledOnce();
        expect(picker().accept).toBe('.sav');
        expect(save.read).not.toHaveBeenCalled();

        await chooseFile([SAVE_FILE]);

        expect(save.read).toHaveBeenCalledExactlyOnceWith(SAVE_FILE);
        expect(summary()).toBeUndefined();
      });

      it('annonce la lecture, puis importe quand le relevé arrive', async () => {
        await chooseFile([SAVE_FILE]);

        expect(text('.import-status')).toBe('Lecture de la sauvegarde…');
        expect(element.querySelector('.import-status')?.getAttribute('role')).toBe('status');
        expect(importButton().getAttribute('aria-disabled')).toBe('true');
        expect(importButton().disabled).toBe(false);

        save.phase.set('computing');
        await stable();
        expect(text('.import-status')).toBe('Lecture de la sauvegarde…');

        save.report.set(reportWith(PROGRESS));
        save.phase.set('ready');
        await stable();

        expect(text('.import-status')).toBe('');
        expect(summary()).toBe(SUMMARY);
        const request = await sentPlan();
        expect(request.request.body.schematicIds).toEqual(PROGRESS.schematicIds);
        expect(request.request.body.mamResearchIds).toBeUndefined();
        request.flush(COMPUTER_PLAN);
      });

      it('n’importe qu’une fois pour cette demande : un relevé plus tard ne remet pas la progression importée', async () => {
        await chooseFile([SAVE_FILE]);
        save.report.set(reportWith(PROGRESS));
        save.phase.set('ready');
        await stable();
        manualButton()!.click();
        await stable();

        save.report.set(reportWith({ ...PROGRESS, highestTier: 2 }));
        await stable();

        expect(summary()).toBeUndefined();
        expect(trees()).toBe(2);
      });

      it('n’importe pas un relevé lu ailleurs, sans demande d’import ici', async () => {
        save.phase.set('ready');
        save.report.set(reportWith(PROGRESS));
        await stable();

        expect(summary()).toBeUndefined();
      });

      it('affiche l’erreur de lecture sous le bouton, sans importer', async () => {
        await chooseFile([SAVE_FILE]);
        save.phase.set('error');
        save.problem.set({ kind: 'read', message: 'Ce fichier n’est pas une sauvegarde de Satisfactory.' });
        await stable();

        const error = element.querySelector('.import-error');
        expect(error?.textContent?.trim()).toBe('Ce fichier n’est pas une sauvegarde de Satisfactory.');
        expect(error?.getAttribute('role')).toBe('alert');
        expect(summary()).toBeUndefined();
        expect(importButton().getAttribute('aria-disabled')).not.toBe('true');
      });

      it('affiche le détail d’une erreur du serveur sur le relevé', async () => {
        await chooseFile([SAVE_FILE]);
        save.phase.set('error');
        save.problem.set({
          kind: 'api',
          problem: { kind: 'invalid-request', detail: 'Sauvegarde trop grosse.', fieldErrors: [] },
        });
        await stable();

        expect(text('.import-error')).toBe('Sauvegarde trop grosse.');
      });

      it('n’affiche pas l’erreur d’un fichier déposé ailleurs, et n’importe pas son relevé après coup', async () => {
        save.phase.set('error');
        save.problem.set({ kind: 'read', message: 'Illisible.' });
        await stable();
        expect(element.querySelector('.import-error')).toBeNull();

        save.problem.set(undefined);
        save.report.set(reportWith(PROGRESS));
        save.phase.set('ready');
        await stable();
        expect(summary()).toBeUndefined();
      });

      it('importe au second fichier choisi après une première lecture en erreur', async () => {
        await chooseFile([SAVE_FILE]);
        save.phase.set('error');
        save.problem.set({ kind: 'read', message: 'Illisible.' });
        await stable();

        await chooseFile([SAVE_FILE]);
        expect(element.querySelector('.import-error')).toBeNull();
        save.report.set(reportWith(PROGRESS));
        save.phase.set('ready');
        await stable();

        expect(summary()).toBe(SUMMARY);
      });

      it('n’a qu’un bouton « Importer depuis une sauvegarde » tant qu’aucun relevé n’est là', () => {
        expect(label(importButton())).toBe('Importer depuis une sauvegarde');
        expect(otherButton()).toBeNull();
      });

      it('ignore le clic sur le bouton pendant la lecture, qui garde le focus (aria-disabled)', async () => {
        await chooseFile([SAVE_FILE]);
        const open = vi.spyOn(picker(), 'click');
        importButton().focus();

        await clickImport();

        expect(open).not.toHaveBeenCalled();
        expect(save.read).toHaveBeenCalledOnce();
        expect(document.activeElement).toBe(importButton());
      });

      it('n’importe plus rien quand Réinitialiser passe pendant la lecture (I1)', async () => {
        await chooseFile([SAVE_FILE]);

        await (await loader.getHarness(MatButtonHarness.with({ text: 'Réinitialiser' }))).click();
        save.report.set(reportWith(PROGRESS));
        save.phase.set('ready');
        await stable();

        expect(summary()).toBeUndefined();
        expect(panel.snapshot().schematicIds).toBeNull();
        expect(trees()).toBe(2);
      });

      it('ne lit rien quand le sélecteur se ferme sans fichier', async () => {
        await chooseFile([]);

        expect(save.read).not.toHaveBeenCalled();
      });
    });
  });
});

describe('ObjectivePanel, deux items de même nom (D-105)', () => {
  let http: HttpTestingController;
  let loader: HarnessLoader;
  let element: HTMLElement;

  const stable = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };
  const itemInput = () => loader.getHarness(MatAutocompleteHarness.with({ selector: '.item-input' }));
  const rateInput = () => loader.getHarness(MatInputHarness.with({ selector: '.rate-input' }));
  const clickCalculate = async () => {
    element.querySelector<HTMLButtonElement>('button.calculate')!.click();
    await stable();
  };
  const plans = () => http.match({ method: 'POST', url: '/api/plans' });
  /** Tape le nom commun puis choisit l'option à cette position : les deux options portent le même texte. */
  const choose = async (position: number) => {
    const item = await itemInput();
    await item.enterText('jumeau');
    await (await item.getOptions())[position].click();
    await (await rateInput()).setValue('3');
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: fakeSaveState() }],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ObjectivePanel);
    loader = TestbedHarnessEnvironment.loader(fixture);
    element = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/items').flush([...ITEMS, TWIN_A, TWIN_B]);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await fixture.whenStable();
  });

  it('propose les deux items sous le même nom', async () => {
    const item = await itemInput();
    await item.enterText('jumeau');

    const options = await item.getOptions();
    expect(await Promise.all(options.map(option => option.getText()))).toEqual(['Jumeau (solide)', 'Jumeau (liquide)']);
  });

  it('affiche dans le champ le nom et la forme de l’item choisi (D-110)', async () => {
    await choose(1);

    const item = await itemInput();
    expect(await item.getValue()).toBe('Jumeau (liquide)');
    await item.focus();
    const options = await item.getOptions();
    expect(await Promise.all(options.map(option => option.getText()))).toEqual(['Jumeau (liquide)']);
  });

  it('retrouve l’item tapé à la main avec sa forme (D-110)', async () => {
    await (await itemInput()).enterText('JUMEAU (Liquide)');
    await (await rateInput()).setValue('3');
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body.targets).toEqual([{ itemId: TWIN_B.id, ratePerMinute: 3 }]);
    request.flush(COMPUTER_PLAN);
  });

  it('envoie l’id du premier item quand il est choisi dans la liste', async () => {
    await choose(0);
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body.targets).toEqual([{ itemId: TWIN_A.id, ratePerMinute: 3 }]);
    request.flush(COMPUTER_PLAN);
  });

  it('envoie l’id du second item quand il est choisi dans la liste', async () => {
    await choose(1);
    await clickCalculate();

    const [request] = plans();
    expect(request.request.body.targets).toEqual([{ itemId: TWIN_B.id, ratePerMinute: 3 }]);
    request.flush(COMPUTER_PLAN);
  });

  it('adapte l’unité du débit à l’item choisi parmi les deux', async () => {
    await choose(1);

    expect(element.querySelector('.rate-unit')?.textContent?.trim()).toBe('m³/min');
  });

  it('refuse le nom tapé à la main, qui désigne deux items', async () => {
    await (await itemInput()).enterText('Jumeau');
    await (await rateInput()).setValue('3');
    await clickCalculate();

    expect(plans()).toEqual([]);
    expect(element.querySelector('.item-field mat-error')?.textContent).toContain(
      'Plusieurs items portent ce nom : choisis-le dans la liste.',
    );
  });
});

describe('ObjectivePanel sans recherches du MAM', () => {
  it('n’affiche pas la section quand la liste reçue est vide', async () => {
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: fakeSaveState() }],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ObjectivePanel);
    fixture.detectChanges();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush([]);
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('app-mam-research')).toBeNull();
  });
});

