import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import { UNAVAILABLE_DETAIL } from '../../api/problem';
import { SaveState } from '../../shared/savegame/save-state';
import { ALTERNATES, FACTORY_REPORT, ITEMS, MAM_RESEARCH, RESOURCES } from '../../testing/samples';
import { type FakeSaveState, fakeSaveState, visibleText } from '../test-helpers';
import { FactoryPage } from './factory-page';

describe('FactoryPage', () => {
  let save: FakeSaveState & SaveState;
  let fixture: ComponentFixture<FactoryPage>;
  let element: HTMLElement;

  beforeEach(async () => {
    save = fakeSaveState();
    TestBed.configureTestingModule({
      providers: [provideApi(), provideHttpClientTesting(), { provide: SaveState, useValue: save }],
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
  const titles = () => [...element.querySelectorAll('h2')].map(title => visibleText(title));

  const ready = async () => {
    save.fileName.set('partie.sav');
    save.report.set(FACTORY_REPORT);
    save.phase.set('ready');
    await fixture.whenStable();
  };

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

  it('affiche les trois blocs et la ligne des ignorés une fois le rapport prêt', async () => {
    await ready();

    expect(status()).toBe('partie.sav · Tableau prêt.');
    expect(titles()).toEqual(['Bilan par item', 'Machines arrêtées ou sous-utilisées', 'Électricité']);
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
