import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatButtonHarness } from '@angular/material/button/testing';

import type { SavePhase } from '../../shared/savegame/save-state';
import { visibleText } from '../test-helpers';
import { SaveDrop } from './save-drop';

describe('SaveDrop', () => {
  let fixture: ComponentFixture<SaveDrop>;
  let element: HTMLElement;
  const chosen = vi.fn<(file: File) => void>();
  const cleared = vi.fn<() => void>();

  const render = (phase: SavePhase = 'idle', fileName?: string) => {
    fixture = TestBed.createComponent(SaveDrop);
    fixture.componentRef.setInput('phase', phase);
    fixture.componentRef.setInput('fileName', fileName);
    fixture.componentInstance.chosen.subscribe(chosen);
    fixture.componentInstance.cleared.subscribe(cleared);
    fixture.detectChanges();
    element = fixture.nativeElement;
  };

  const status = () => visibleText(element.querySelector('[role="status"]'));
  const save = new File(['x'], 'partie.sav');

  /** jsdom n'a ni DataTransfer ni FileList écrivable : l'événement porte seulement ce que le composant lit. */
  const dragEvent = (type: string, files: File[] = []) => {
    const event = new Event(type, { bubbles: true, cancelable: true });
    Object.assign(event, { dataTransfer: { files } });
    return event;
  };

  beforeEach(() => {
    chosen.mockReset();
    cleared.mockReset();
  });

  it('propose le bouton « Choisir une sauvegarde » et un sélecteur de fichiers .sav', async () => {
    render();
    const picker = element.querySelector<HTMLInputElement>('input[type="file"]');
    const click = vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(() => undefined);

    const button = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonHarness.with({ text: /Choisir une sauvegarde/ }));
    await button.click();

    expect(picker?.accept).toBe('.sav');
    expect(click).toHaveBeenCalledOnce();
    click.mockRestore();
  });

  it('rappelle que le fichier reste sur l’ordinateur et où le jeu range ses sauvegardes', () => {
    render();

    expect(visibleText(element)).toContain('Le fichier reste sur votre ordinateur ; seul le relevé des machines est envoyé.');
    expect(visibleText(element.querySelector('code'))).toBe(String.raw`%LOCALAPPDATA%\FactoryGame\Saved\SaveGames`);
  });

  it('émet le fichier choisi, puis vide le sélecteur pour qu’un même fichier puisse être rechoisi', () => {
    render();
    const picker = element.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(picker, 'files', { value: [save], configurable: true });

    picker.dispatchEvent(new Event('change'));

    expect(chosen).toHaveBeenCalledExactlyOnceWith(save);
    expect(picker.value).toBe('');
  });

  it('n’émet rien quand le sélecteur est fermé sans choix', () => {
    render();
    const picker = element.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(picker, 'files', { value: [], configurable: true });

    picker.dispatchEvent(new Event('change'));

    expect(chosen).not.toHaveBeenCalled();
  });

  it('émet le premier fichier déposé sur la zone', () => {
    render();
    const zone = element.querySelector('.zone')!;
    const dropped = dragEvent('drop', [save, new File(['y'], 'autre.sav')]);

    zone.dispatchEvent(dropped);

    expect(chosen).toHaveBeenCalledExactlyOnceWith(save);
    expect(dropped.defaultPrevented).toBe(true);
  });

  it('ne retient pas un dépôt sans fichier (du texte glissé, par exemple)', () => {
    render();

    element.querySelector('.zone')!.dispatchEvent(dragEvent('drop'));

    expect(chosen).not.toHaveBeenCalled();
  });

  it('surligne la zone pendant qu’un fichier la survole, et seulement alors', () => {
    render();
    const zone = element.querySelector('.zone')!;
    const over = dragEvent('dragover');

    zone.dispatchEvent(over);
    fixture.detectChanges();
    expect(over.defaultPrevented).toBe(true);
    expect(zone.classList).toContain('dragging');

    zone.dispatchEvent(dragEvent('dragleave'));
    fixture.detectChanges();
    expect(zone.classList).not.toContain('dragging');

    zone.dispatchEvent(over);
    zone.dispatchEvent(dragEvent('drop'));
    fixture.detectChanges();
    expect(zone.classList).not.toContain('dragging');
  });

  it('annonce chaque état dans une région role="status" présente dès le départ', () => {
    render();
    expect(element.querySelectorAll('[role="status"]')).toHaveLength(1);
    expect(status()).toBe('Aucune sauvegarde chargée.');

    for (const [phase, expected] of [
      ['reading', 'partie.sav · Lecture de la sauvegarde…'],
      ['computing', 'partie.sav · Calcul du tableau…'],
      ['ready', 'partie.sav · Tableau prêt.'],
      ['error', 'partie.sav · Échec du chargement.'],
    ] as const) {
      fixture.componentRef.setInput('phase', phase);
      fixture.componentRef.setInput('fileName', 'partie.sav');
      fixture.detectChanges();
      expect(status()).toBe(expected);
    }
  });

  it('montre une barre de progression nommée pendant la lecture et le calcul, et jamais autrement', () => {
    for (const [phase, expected] of [
      ['idle', false],
      ['reading', true],
      ['computing', true],
      ['ready', false],
      ['error', false],
    ] as const) {
      render(phase, 'partie.sav');
      const bar = element.querySelector('mat-progress-bar');
      expect(bar !== null).toBe(expected);
      if (bar) {
        expect(bar.getAttribute('aria-label')).toBeTruthy();
      }
    }
  });

  it('propose d’effacer la sauvegarde une fois lue ou refusée, pas avant', async () => {
    for (const phase of ['idle', 'reading', 'computing'] as const) {
      render(phase, 'partie.sav');
      expect(element.querySelector('.clear')).toBeNull();
    }

    render('ready', 'partie.sav');
    const clear = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonHarness.with({ text: /Retirer la sauvegarde/ }));
    await clear.click();

    expect(cleared).toHaveBeenCalledOnce();
    fixture.detectChanges();
    expect(document.activeElement).toBe(element.querySelector('button:not(.clear)'));
    render('error', 'partie.sav');
    expect(element.querySelector('.clear')).not.toBeNull();
  });

  describe('en barre compacte', () => {
    const renderCompact = (phase: SavePhase = 'ready') => {
      render(phase, 'partie.sav');
      fixture.componentRef.setInput('compact', true);
      fixture.detectChanges();
    };

    it('tient sur une ligne : nom du fichier, état, « Changer de sauvegarde » et « Retirer la sauvegarde »', () => {
      renderCompact();

      expect(status()).toBe('partie.sav · Tableau prêt.');
      expect(visibleText(element.querySelector('button:not(.clear)'))).toBe('folder_open Changer de sauvegarde');
      expect(element.querySelector('.clear')).not.toBeNull();
      expect(element.querySelector('.zone')?.classList).toContain('compact');
    });

    it('laisse de côté la consigne de glisser-déposer et le rappel sur la confidentialité', () => {
      renderCompact();

      expect(element.querySelector('.or')).toBeNull();
      expect(element.querySelector('.privacy')).toBeNull();
    });

    it('accepte toujours un fichier déposé sur la barre', () => {
      renderCompact();

      element.querySelector('.zone')!.dispatchEvent(dragEvent('drop', [save]));

      expect(chosen).toHaveBeenCalledExactlyOnceWith(save);
    });
  });
});
