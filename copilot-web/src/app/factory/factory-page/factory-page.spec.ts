import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatExpansionPanelHarness } from '@angular/material/expansion/testing';

import { provideApi } from '../../api/api.config';
import { UNAVAILABLE_DETAIL } from '../../api/problem';
import { SaveState } from '../../shared/savegame/save-state';
import { ALTERNATES, FACTORY_REPORT, ITEMS, MAM_RESEARCH, RESOURCES } from '../../testing/samples';
import { AssistantState } from '../assistant/assistant-state';
import {
  type FakeAssistantState,
  type FakeSaveState,
  fakeAssistantState,
  fakeSaveState,
  visibleText,
} from '../test-helpers';
import { FactoryPage } from './factory-page';

describe('FactoryPage', () => {
  let save: FakeSaveState & SaveState;
  let assistant: FakeAssistantState & AssistantState;
  let fixture: ComponentFixture<FactoryPage>;
  let element: HTMLElement;

  beforeEach(async () => {
    save = fakeSaveState();
    assistant = fakeAssistantState();
    TestBed.configureTestingModule({
      providers: [
        provideApi(),
        provideHttpClientTesting(),
        { provide: SaveState, useValue: save },
        { provide: AssistantState, useValue: assistant },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FactoryPage);
    element = fixture.nativeElement;
    fixture.autoDetectChanges();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await fixture.whenStable();
  });

  const status = () => visibleText(element.querySelector('[role="status"]'));
  const titles = () =>
    [...element.querySelectorAll('.section > mat-expansion-panel-header mat-panel-title')].map(title => visibleText(title));

  const ready = async () => {
    save.fileName.set('partie.sav');
    save.report.set(FACTORY_REPORT);
    save.phase.set('ready');
    await fixture.whenStable();
  };

  it('relit le statut de l’assistant à sa création', () => {
    expect(assistant.reloadStatus).toHaveBeenCalledOnce();
  });

  it('arrête la réponse en cours de l’assistant quand la page est détruite', () => {
    expect(assistant.stop).not.toHaveBeenCalled();

    fixture.destroy();

    expect(assistant.stop).toHaveBeenCalledOnce();
  });

  it('invite à choisir une sauvegarde tant qu’aucune n’est chargée', () => {
    expect(visibleText(element.querySelector('.empty-state'))).toBe('Choisissez une sauvegarde pour voir l’état de votre usine.');
    expect(status()).toBe('Aucune sauvegarde chargée.');
    expect(titles()).toEqual([]);
    expect(element.querySelector('[role="alert"]')).toBeNull();
  });

  it('annonce la lecture puis le calcul, sans invite ni tableau', async () => {
    save.fileName.set('partie.sav');
    save.phase.set('reading');
    await fixture.whenStable();
    expect(status()).toBe('partie.sav · Lecture de la sauvegarde…');
    expect(element.querySelector('mat-progress-bar')).not.toBeNull();
    expect(element.querySelector('.empty-state')).toBeNull();

    save.phase.set('computing');
    await fixture.whenStable();
    expect(status()).toBe('partie.sav · Calcul du tableau…');
    expect(titles()).toEqual([]);
  });

  it('affiche l’assistant, les trois blocs et la ligne des ignorés une fois le rapport prêt', async () => {
    await ready();

    expect(status()).toBe('partie.sav · Tableau prêt.');
    expect(titles()).toEqual(['Assistant', 'Bilan par item', 'Machines arrêtées ou sous-utilisées', 'Électricité']);
    expect(element.querySelector('.empty-state')).toBeNull();
    expect(element.querySelector('app-ignored-summary details')).not.toBeNull();
  });

  it('nomme les items du bilan avec le catalogue du jeu', async () => {
    await ready();
    const names = [...element.querySelectorAll('app-balance-table td.mat-column-item')].map(cell => visibleText(cell));

    expect(names).toEqual(['Pétrole brut', 'Minerai de cuivre', 'Circuit imprimé', 'Plastique', 'Ordinateur']);
  });

  it('remplit chaque bloc avec le rapport', async () => {
    await ready();

    expect(element.querySelectorAll('app-balance-table tr.mat-mdc-row')).toHaveLength(FACTORY_REPORT.balance.length);
    expect(element.querySelectorAll('app-underused-list mat-expansion-panel')).toHaveLength(FACTORY_REPORT.underused.length);
    expect(visibleText(element.querySelector('app-power-summary .card.balance .value'))).toBe('+230 MW');
  });

  it('n’affiche pas l’ancien rapport pendant la lecture d’une autre sauvegarde', async () => {
    await ready();

    save.phase.set('reading');
    await fixture.whenStable();

    expect(titles()).toEqual([]);
  });

  it('affiche tel quel le message d’une sauvegarde illisible, dans un bandeau role="alert"', async () => {
    save.fileName.set('notes.txt');
    save.phase.set('error');
    save.problem.set({ kind: 'read', message: 'Ce fichier n’est pas une sauvegarde lisible de Satisfactory.' });
    await fixture.whenStable();

    expect(visibleText(element.querySelector('app-problem-banner[role="alert"]'))).toContain(
      'Ce fichier n’est pas une sauvegarde lisible de Satisfactory.',
    );
    expect(status()).toBe('notes.txt · Échec du chargement.');
    expect(titles()).toEqual([]);
    expect(element.querySelector('.empty-state')).toBeNull();
  });

  it('affiche le detail d’un refus du serveur, sans proposer de réessayer', async () => {
    save.phase.set('error');
    save.problem.set({
      kind: 'api',
      problem: { kind: 'refused', detail: 'Le relevé dépasse 16 Mo.' },
    });
    await fixture.whenStable();

    const banner = element.querySelector('app-problem-banner');
    // « error » est la ligature de l'icône du bandeau.
    expect(visibleText(banner)).toBe('error Le relevé dépasse 16 Mo.');
    expect(banner?.querySelector('button')).toBeNull();
  });

  it('demande de redéposer la sauvegarde quand le serveur ne répond pas', async () => {
    save.phase.set('error');
    save.problem.set({ kind: 'api', problem: { kind: 'unavailable', detail: UNAVAILABLE_DETAIL } });
    await fixture.whenStable();

    expect(visibleText(element.querySelector('app-problem-banner'))).toBe(
      `error ${UNAVAILABLE_DETAIL} Déposez à nouveau la sauvegarde pour réessayer.`,
    );
  });

  describe('accordéon', () => {
    const sectionTitles = ['Assistant', 'Bilan par item', 'Machines arrêtées ou sous-utilisées', 'Électricité'];
    const [ASSISTANT, BALANCE, UNDERUSED, POWER] = [0, 1, 2, 3];

    const panels = () =>
      TestbedHarnessEnvironment.loader(fixture).getAllHarnesses(MatExpansionPanelHarness.with({ selector: '.section' }));
    const expanded = async () => Promise.all((await panels()).map(panel => panel.isExpanded()));
    const toggle = async (index: number) => (await panels())[index].toggle();
    /** Résumé de l'en-tête d'un panneau (jamais celui des panneaux de machines, imbriqués dans le contenu). */
    const summary = (selector: string) =>
      element.querySelector(`.section.${selector} > mat-expansion-panel-header mat-panel-description`);

    it('range les quatre sections dans un accordéon non multiple de quatre panneaux, dans l’ordre de l’écran', async () => {
      await ready();

      expect(titles()).toEqual(sectionTitles);
      expect(element.querySelectorAll('mat-accordion.accordion > .section')).toHaveLength(4);
      expect(element.querySelector('mat-accordion.accordion')!.classList).not.toContain('mat-accordion-multi');
    });

    it('met le chat de l’assistant dans le premier panneau', async () => {
      await ready();

      expect(element.querySelectorAll('.section')[ASSISTANT].querySelector('app-assistant-panel')).not.toBeNull();
      expect(element.querySelectorAll('app-assistant-panel')).toHaveLength(1);
    });

    it('n’ouvre aucune section à l’arrivée d’un rapport', async () => {
      await ready();

      expect(await expanded()).toEqual([false, false, false, false]);
    });

    it('ferme la section ouverte quand on en ouvre une autre', async () => {
      await ready();

      await toggle(UNDERUSED);
      expect(await expanded()).toEqual([false, false, true, false]);

      await toggle(POWER);
      expect(await expanded()).toEqual([false, false, false, true]);

      await toggle(ASSISTANT);
      expect(await expanded()).toEqual([true, false, false, false]);
    });

    it('referme une section en recliquant son en-tête, jusqu’à tout refermer', async () => {
      await ready();

      await toggle(BALANCE);
      expect(await expanded()).toEqual([false, true, false, false]);

      await toggle(BALANCE);
      expect(await expanded()).toEqual([false, false, false, false]);

      await toggle(POWER);
      expect(await expanded()).toEqual([false, false, false, true]);
    });

    it('referme tout quand une autre sauvegarde est lue', async () => {
      await ready();
      await toggle(UNDERUSED);

      save.phase.set('reading');
      await fixture.whenStable();
      await ready();

      expect(await expanded()).toEqual([false, false, false, false]);
    });

    it('garde le focus sur l’en-tête de la section que l’on ouvre, un bouton pour le clavier', async () => {
      await ready();
      const header = element.querySelector<HTMLElement>('.section.underused-panel > mat-expansion-panel-header')!;

      header.focus();
      header.click();
      await fixture.whenStable();

      expect(document.activeElement).toBe(header);
      expect(header.getAttribute('aria-expanded')).toBe('true');
      expect(header.getAttribute('role')).toBe('button');
    });

    it('n’a ni sommaire, ni zone de défilement', async () => {
      await ready();

      expect(element.querySelector('nav')).toBeNull();
      expect(element.querySelector('.sections')).toBeNull();
    });

    it('garde la barre de dépôt hors de l’accordéon, compacte une fois la sauvegarde lue', async () => {
      expect(element.querySelector('.zone.compact')).toBeNull();

      await ready();

      expect(element.querySelector('.accordion app-save-drop')).toBeNull();
      expect(element.querySelector('.top app-save-drop')).not.toBeNull();
      expect(element.querySelector('app-save-drop .zone.compact')).not.toBeNull();
      expect(visibleText(element.querySelector('app-save-drop button'))).toContain('Changer de sauvegarde');
    });

    it('range les éléments ignorés en bas de la section Électricité', async () => {
      await ready();

      expect(element.querySelector('.section.power-panel app-ignored-summary')).not.toBeNull();
    });

    describe('résumés', () => {
      it('n’affiche le résumé que sur un en-tête replié : la section ouverte n’a que son titre', async () => {
        await ready();
        for (const panel of ['assistant-panel', 'balance-panel', 'underused-panel', 'power-panel']) {
          expect(summary(panel)).not.toBeNull();
        }

        await toggle(BALANCE);

        expect(summary('balance-panel')).toBeNull();
        expect(summary('assistant-panel')).not.toBeNull();
        expect(summary('underused-panel')).not.toBeNull();
        expect(summary('power-panel')).not.toBeNull();
      });

      it('résume l’assistant par le résumé de son état, replié seulement, avec l’infobulle', async () => {
        await ready();

        expect(visibleText(summary('assistant-panel'))).toBe('Posez une question sur votre usine');
        expect(summary('assistant-panel')!.getAttribute('title')).toBe('Posez une question sur votre usine');

        assistant.summary.set('Réponse en cours…');
        await fixture.whenStable();
        expect(visibleText(summary('assistant-panel'))).toBe('Réponse en cours…');

        await toggle(ASSISTANT);
        expect(summary('assistant-panel')).toBeNull();
      });

      it('fait réapparaître le résumé d’une section refermée, et disparaître celui de la section ouverte', async () => {
        await ready();

        await toggle(UNDERUSED);
        expect(summary('balance-panel')).not.toBeNull();
        expect(summary('underused-panel')).toBeNull();

        await toggle(UNDERUSED);
        expect(summary('underused-panel')).not.toBeNull();
        expect(await expanded()).toEqual([false, false, false, false]);
      });

      it('résume le bilan : items en déficit et production inconnue', async () => {
        await ready();

        expect(visibleText(summary('balance-panel'))).toBe('1 item en déficit 2 en production inconnue');
      });

      it('résume les machines : leur nombre et la plus grosse perte', async () => {
        await ready();

        expect(visibleText(summary('underused-panel'))).toBe('7 machines plus grosse perte : −40 /min de Plastique');
      });

      it('dit, comme le panneau, qu’aucune machine n’est arrêtée ou sous-utilisée quand il n’y a aucun groupe', async () => {
        save.report.set({ ...FACTORY_REPORT, underused: [] });
        save.phase.set('ready');
        await fixture.whenStable();

        expect(visibleText(summary('underused-panel'))).toBe('Aucune machine arrêtée ou sous-utilisée');
      });

      it('dit qu’aucun item n’est en déficit, sans parler de production inconnue quand il n’y en a pas', async () => {
        save.report.set({ ...FACTORY_REPORT, balance: [FACTORY_REPORT.balance[3], FACTORY_REPORT.balance[4]] });
        save.phase.set('ready');
        await fixture.whenStable();

        expect(visibleText(summary('balance-panel'))).toBe('Aucun item en déficit');
      });

      it('résume l’électricité : écart signé, puissance produite et consommée', async () => {
        await ready();

        expect(visibleText(summary('power-panel'))).toBe('+230 MW 840 MW produits / 610 MW consommés');
        expect(summary('power-panel')!.querySelector('.negative')).toBeNull();
      });

      it('n’écrit en police à chasse fixe que les nombres', async () => {
        await ready();

        const mono = (selector: string) =>
          [...summary(selector)!.querySelectorAll('.mono')].map(segment => visibleText(segment));
        expect(mono('underused-panel')).toEqual(['7', '−40 /min']);
        expect(mono('power-panel')).toEqual(['+230 MW', '840 MW', '610 MW']);
        expect(visibleText(summary('underused-panel')!.querySelector('.part span:not(.mono)'))).toBe('machines');
      });

      it('porte le texte complet du résumé en infobulle, pour ce que l’en-tête tronque', async () => {
        await ready();

        expect(summary('underused-panel')!.getAttribute('title')).toBe('7 machines · plus grosse perte : −40 /min de Plastique');
        expect(summary('power-panel')!.getAttribute('title')).toBe('+230 MW · 840 MW produits / 610 MW consommés');
      });

      it('écrit en erreur un écart d’électricité négatif', async () => {
        save.report.set({ ...FACTORY_REPORT, power: { ...FACTORY_REPORT.power, producedMW: 500, balanceMW: -110 } });
        save.phase.set('ready');
        await fixture.whenStable();

        expect(visibleText(summary('power-panel')!.querySelector('.negative'))).toBe('−110 MW');
      });
    });

    describe('tout refermé', () => {
      const hint = () => visibleText(element.querySelector('.all-closed'));

      it('invite à ouvrir une section quand aucune ne l’est, et seulement alors', async () => {
        await ready();
        expect(hint()).toBe('Ouvrez une section pour voir son détail.');

        await toggle(BALANCE);
        expect(hint()).toBe('');

        await toggle(BALANCE);
        expect(hint()).toBe('Ouvrez une section pour voir son détail.');
      });
    });
  });

  describe('dépôt sur la page', () => {
    const file = new File(['x'], 'partie.sav');
    const dragEvent = (type: 'dragover' | 'drop', files: File[] = [file], types = ['Files']) => {
      const event = new Event(type, { bubbles: true, cancelable: true });
      Object.defineProperty(event, 'dataTransfer', { value: { files, types } });
      return event;
    };

    it('lit une sauvegarde lâchée n’importe où quand la barre est compacte, au lieu de la laisser ouvrir par le navigateur', async () => {
      await ready();
      const over = dragEvent('dragover');
      const drop = dragEvent('drop');

      element.querySelector('.accordion')!.dispatchEvent(over);
      element.querySelector('.accordion')!.dispatchEvent(drop);

      expect(over.defaultPrevented).toBe(true);
      expect(drop.defaultPrevented).toBe(true);
      expect(save.read).toHaveBeenCalledExactlyOnceWith(file);
    });

    it('lit une seule fois une sauvegarde lâchée sur la barre de dépôt elle-même', async () => {
      await ready();

      element.querySelector('app-save-drop .zone')!.dispatchEvent(dragEvent('drop'));

      expect(save.read).toHaveBeenCalledExactlyOnceWith(file);
    });

    it('laisse le navigateur faire quand la grande zone de dépôt est affichée, hors de cette zone', () => {
      const over = dragEvent('dragover');
      const drop = dragEvent('drop');

      element.querySelector('.empty-state')!.dispatchEvent(over);
      element.querySelector('.empty-state')!.dispatchEvent(drop);

      expect(over.defaultPrevented).toBe(false);
      expect(drop.defaultPrevented).toBe(false);
      expect(save.read).not.toHaveBeenCalled();
    });

    it('ignore ce qui n’est pas un fichier', async () => {
      await ready();
      const over = dragEvent('dragover', [], ['text/plain']);

      element.querySelector('.accordion')!.dispatchEvent(over);
      element.querySelector('.accordion')!.dispatchEvent(dragEvent('drop', []));

      expect(over.defaultPrevented).toBe(false);
      expect(save.read).not.toHaveBeenCalled();
    });
  });

  describe('barre de dépôt pendant la relecture', () => {
    const compact = () => element.querySelector('app-save-drop .zone.compact') !== null;

    it('reste compacte quand on relit une sauvegarde déjà affichée, pour que la page ne saute pas', async () => {
      await ready();

      save.phase.set('reading');
      await fixture.whenStable();
      expect(compact()).toBe(true);

      save.phase.set('computing');
      await fixture.whenStable();
      expect(compact()).toBe(true);

      save.phase.set('ready');
      await fixture.whenStable();
      expect(compact()).toBe(true);
    });

    it('garde la grande zone pour une première lecture, et après une erreur', async () => {
      save.fileName.set('partie.sav');
      save.phase.set('reading');
      await fixture.whenStable();
      expect(compact()).toBe(false);

      save.phase.set('error');
      save.problem.set({ kind: 'read', message: 'Illisible.' });
      await fixture.whenStable();
      save.phase.set('reading');
      await fixture.whenStable();
      expect(compact()).toBe(false);
    });
  });

  it('transmet à SaveState le fichier choisi et l’effacement', async () => {
    const file = new File(['x'], 'partie.sav');
    const picker = element.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(picker, 'files', { value: [file], configurable: true });
    picker.dispatchEvent(new Event('change'));

    expect(save.read).toHaveBeenCalledExactlyOnceWith(file);

    await ready();
    element.querySelector<HTMLButtonElement>('.clear')!.click();

    expect(save.clear).toHaveBeenCalledOnce();
  });
});
