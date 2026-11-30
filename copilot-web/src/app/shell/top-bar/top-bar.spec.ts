import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { provideApi } from '../../api/api.config';
import { ALTERNATES, ITEMS, MAM_RESEARCH, RESOURCES } from '../../testing/samples';
import { TopBar } from './top-bar';

describe('TopBar', () => {
  let http: HttpTestingController;

  const badge = (element: HTMLElement) => element.querySelector('.data-badge .badge-text')?.textContent?.trim();

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideApi(),
        provideHttpClientTesting(),
        provideRouter([
          { path: '', children: [] },
          { path: 'usine', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('affiche le titre et le sous-titre de l’application', () => {
    const fixture = TestBed.createComponent(TopBar);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;

    expect(element.textContent).toContain('Satisfactory Copilot');
    expect(element.textContent).toContain('Planificateur d’usine');
    http.match(() => true).forEach(request => request.flush([]));
  });

  it('annonce le chargement des données du jeu', () => {
    const fixture = TestBed.createComponent(TopBar);
    fixture.detectChanges();

    expect(badge(fixture.nativeElement)).toBe('Données du jeu…');
    http.match(() => true).forEach(request => request.flush([]));
  });

  it('compte les items une fois le catalogue chargé', async () => {
    const fixture = TestBed.createComponent(TopBar);
    fixture.detectChanges();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await fixture.whenStable();

    expect(badge(fixture.nativeElement)).toBe(`Données du jeu · ${ITEMS.length} items`);
  });

  it('signale des données du jeu indisponibles', async () => {
    const fixture = TestBed.createComponent(TopBar);
    fixture.detectChanges();
    http.expectOne('/api/items').flush(null, { status: 0, statusText: 'Unknown Error' });
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await fixture.whenStable();

    expect(badge(fixture.nativeElement)).toBe('Données du jeu indisponibles');
    expect(fixture.nativeElement.querySelector('.data-badge.error')).not.toBeNull();
  });

  describe('navigation', () => {
    const links = (element: HTMLElement) => [...element.querySelectorAll<HTMLAnchorElement>('nav a')];

    it('propose les liens « Planificateur » et « Mon usine » dans une navigation nommée', () => {
      const fixture = TestBed.createComponent(TopBar);
      fixture.detectChanges();
      const element: HTMLElement = fixture.nativeElement;

      expect(element.querySelector('nav')?.getAttribute('aria-label')).toBe('Navigation principale');
      expect(links(element).map(link => [link.textContent?.trim(), link.getAttribute('href')])).toEqual([
        ['Planificateur', '/'],
        ['Mon usine', '/usine'],
      ]);
      http.match(() => true).forEach(request => request.flush([]));
    });

    it('marque le lien de la page ouverte avec aria-current="page", et lui seul', async () => {
      const harness = await RouterTestingHarness.create();
      const fixture = TestBed.createComponent(TopBar);
      fixture.autoDetectChanges();
      http.match(() => true).forEach(request => request.flush([]));
      const current = () =>
        links(fixture.nativeElement)
          .filter(link => link.getAttribute('aria-current') === 'page')
          .map(link => link.textContent?.trim());

      await harness.navigateByUrl('/');
      await fixture.whenStable();
      expect(current()).toEqual(['Planificateur']);

      await harness.navigateByUrl('/usine');
      await fixture.whenStable();
      expect(current()).toEqual(['Mon usine']);
      expect(links(fixture.nativeElement)[1].classList).toContain('active');
    });
  });
});
