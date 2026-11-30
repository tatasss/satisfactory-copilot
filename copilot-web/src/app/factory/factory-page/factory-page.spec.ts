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

  describe('sections plein écran', () => {
    const sectionTitles = ['Bilan par item', 'Machines arrêtées ou sous-utilisées', 'Électricité'];

    it('range les trois blocs dans la zone de défilement, chacun aimanté à son début', async () => {
      await ready();
      const scroller = element.querySelector('.sections')!;
      const sections = [...scroller.querySelectorAll(':scope > section')];

      expect(sections.map(section => visibleText(section.querySelector('h2')))).toEqual(sectionTitles);
      for (const section of sections) {
        expect(getComputedStyle(section).scrollSnapAlign).toBe('start');
      }
      // jsdom ne garde que l'axe du raccourci « y proximity » ; la force de l'aimantation se vérifie dans le navigateur.
      expect(getComputedStyle(scroller).scrollSnapType).toMatch(/^y/);
      expect(getComputedStyle(scroller).overflowY).toBe('auto');
    });

    it('garde la barre de dépôt hors de la zone de défilement, compacte une fois la sauvegarde lue', async () => {
      expect(element.querySelector('.sections app-save-drop')).toBeNull();
      expect(element.querySelector('.zone.compact')).toBeNull();

      await ready();

      expect(element.querySelector('.sections app-save-drop')).toBeNull();
      expect(element.querySelector('.top app-save-drop')).not.toBeNull();
      expect(element.querySelector('app-save-drop .zone.compact')).not.toBeNull();
      expect(visibleText(element.querySelector('app-save-drop button'))).toContain('Changer de sauvegarde');
    });

    it('range les éléments ignorés en bas de la section Électricité', async () => {
      await ready();

      expect(element.querySelector('section.power app-ignored-summary')).not.toBeNull();
    });

    it('propose un sommaire « Sections » de trois boutons, avant la zone de défilement, seulement une fois le rapport prêt', async () => {
      expect(element.querySelector('nav')).toBeNull();

      await ready();
      const nav = element.querySelector('nav[aria-label="Sections"]')!;
      const buttons = [...nav.querySelectorAll('button')];

      expect(buttons.map(button => button.getAttribute('aria-label'))).toEqual(sectionTitles);
      expect(buttons.map(button => button.type)).toEqual(['button', 'button', 'button']);
      expect(nav.querySelector('a')).toBeNull();
      expect(nav.compareDocumentPosition(element.querySelector('.sections')!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    });

    it('rend la zone de défilement atteignable au clavier, et les titres focalisables par programme', async () => {
      await ready();
      const region = element.querySelector('.sections')!;

      expect(region.getAttribute('tabindex')).toBe('0');
      expect(region.getAttribute('role')).toBe('region');
      expect(region.getAttribute('aria-label')).toBe('Sections de l’usine');
      expect([...element.querySelectorAll('h2')].map(title => title.getAttribute('tabindex'))).toEqual(['-1', '-1', '-1']);
    });

    it('marque la première section comme courante, sans IntersectionObserver', async () => {
      await ready();
      const current = [...element.querySelectorAll('nav [aria-current]')];

      expect(current.map(button => button.getAttribute('aria-label'))).toEqual(['Bilan par item']);
    });

    describe('navigation', () => {
      let intersections: { callback: IntersectionObserverCallback; options?: IntersectionObserverInit }[];
      let scrollIntoView: ReturnType<typeof vi.fn<(arg?: boolean | ScrollIntoViewOptions) => void>>;
      let reducedMotion: boolean;

      beforeEach(() => {
        intersections = [];
        reducedMotion = false;
        vi.stubGlobal(
          'IntersectionObserver',
          class {
            constructor(callback: IntersectionObserverCallback, options?: IntersectionObserverInit) {
              intersections.push({ callback, options });
            }
            observe() {
              // Les entrées sont notifiées à la main.
            }
            unobserve() {
              // Idem.
            }
            disconnect() {
              // Idem.
            }
          },
        );
        scrollIntoView = vi.fn();
        Element.prototype.scrollIntoView = scrollIntoView as Element['scrollIntoView'];
        vi.stubGlobal('matchMedia', (query: string) => ({ matches: reducedMotion && query.includes('reduced-motion') }));
      });

      afterEach(() => {
        vi.unstubAllGlobals();
        delete (Element.prototype as Partial<Element>).scrollIntoView;
      });

      const dots = () => [...element.querySelectorAll<HTMLButtonElement>('nav button')];
      const current = () =>
        dots().filter(dot => dot.hasAttribute('aria-current')).map(dot => sectionTitles[dots().indexOf(dot)]);
      const [balanceTitle, underusedTitle, powerTitle] = sectionTitles;
      /** jsdom ne mesure rien : on pose les dimensions que le navigateur donnerait à la zone de défilement. */
      const scrollTo = (scrollTop: number, clientHeight = 500, scrollHeight = 1500) => {
        const region = element.querySelector('.sections')!;
        Object.defineProperties(region, {
          scrollTop: { value: scrollTop, configurable: true },
          clientHeight: { value: clientHeight, configurable: true },
          scrollHeight: { value: scrollHeight, configurable: true },
        });
        region.dispatchEvent(new Event('scroll'));
      };

      it('suit la section qui traverse le milieu de la zone de défilement', async () => {
        await ready();
        const section = element.querySelector('section.underused')!;
        const { callback, options } = intersections[intersections.length - 1];

        expect(options?.root).toBe(element.querySelector('.sections'));
        callback([{ target: section, isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver);
        await fixture.whenStable();

        expect(current()).toEqual([underusedTitle]);
      });

      it('ignore une section qui sort de la bande centrale', async () => {
        await ready();
        const { callback } = intersections[intersections.length - 1];
        const [balance, underused] = [element.querySelector('section.balance')!, element.querySelector('section.underused')!];

        callback([{ target: underused, isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver);
        callback([{ target: balance, isIntersecting: false } as IntersectionObserverEntry], {} as IntersectionObserver);
        await fixture.whenStable();

        expect(current()).toEqual([underusedTitle]);
      });

      it('fait défiler en douceur jusqu’à la section choisie, sans changer d’adresse', async () => {
        await ready();

        dots()[2].click();
        await fixture.whenStable();

        expect(scrollIntoView.mock.contexts[0]).toBe(element.querySelector('section.power'));
        expect(scrollIntoView).toHaveBeenCalledWith({ behavior: 'smooth', block: 'start' });
        expect(current()).toEqual([powerTitle]);
      });

      it('met le focus sur le titre de la section choisie, sans faire défiler', async () => {
        await ready();
        const title = element.querySelector<HTMLElement>('#underused-title')!;
        const focus = vi.spyOn(title, 'focus');

        dots()[1].click();

        expect(focus).toHaveBeenCalledWith({ preventScroll: true });
        expect(document.activeElement).toBe(title);
      });

      it('fait de la dernière section la courante tout en bas de la zone, même si le milieu n’y arrive pas', async () => {
        await ready();

        scrollTo(1000);
        await fixture.whenStable();

        expect(current()).toEqual([powerTitle]);
      });

      it('compte un pixel d’arrondi pour dire que l’on est en bas', async () => {
        await ready();

        scrollTo(998);
        await fixture.whenStable();
        expect(current()).toEqual([balanceTitle]);

        scrollTo(999);
        await fixture.whenStable();
        expect(current()).toEqual([powerTitle]);
      });

      it('reprend la section qui croise le milieu de la zone en quittant le bas', async () => {
        await ready();
        const rect = (top: number, bottom: number) => ({ top, bottom, height: bottom - top }) as DOMRect;
        element.querySelector('.sections')!.getBoundingClientRect = () => rect(0, 500);
        element.querySelector('section.balance')!.getBoundingClientRect = () => rect(-900, -400);
        element.querySelector('section.underused')!.getBoundingClientRect = () => rect(-400, 300);
        element.querySelector('section.power')!.getBoundingClientRect = () => rect(300, 800);
        scrollTo(1000);

        scrollTo(900);
        await fixture.whenStable();

        expect(current()).toEqual([underusedTitle]);
      });

      it('ne change pas de section au défilement quand on n’est pas en bas', async () => {
        await ready();

        scrollTo(400);
        await fixture.whenStable();

        expect(current()).toEqual([balanceTitle]);
      });

      it('saute sans animation quand l’utilisateur préfère moins de mouvement', async () => {
        reducedMotion = true;
        await ready();

        dots()[1].click();

        expect(scrollIntoView).toHaveBeenCalledWith({ behavior: 'instant', block: 'start' });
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

      element.querySelector('.sections')!.dispatchEvent(over);
      element.querySelector('.sections')!.dispatchEvent(drop);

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

      element.querySelector('.sections')!.dispatchEvent(over);
      element.querySelector('.sections')!.dispatchEvent(dragEvent('drop', []));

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
