import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { provideApi } from './api/api.config';
import { routes } from './app.routes';
import { fakeSaveState } from './factory/test-helpers';
import { SaveState } from './shared/savegame/save-state';

describe('routes', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideApi(),
        provideHttpClientTesting(),
        { provide: SaveState, useValue: fakeSaveState() },
      ],
    });
  });

  it('ouvre « Mon usine » sur /usine, avec son titre', async () => {
    const harness = await RouterTestingHarness.create();
    const pending = harness.navigateByUrl('/usine');
    const http = TestBed.inject(HttpTestingController);
    // Les requêtes du catalogue partent dès le chargement de l'écran : on les attend, sans compter sur un délai.
    await vi.waitFor(() => expect(http.match(() => true).map(request => request.flush([]))).not.toHaveLength(0));
    await pending;

    expect(harness.routeNativeElement?.localName).toBe('app-factory-page');
    expect(TestBed.inject(Title).getTitle()).toBe('Mon usine · Satisfactory Copilot');
  });

  it('ne termine aucune route par un segment qui contient un point (nginx, D-57)', () => {
    for (const route of routes) {
      expect(route.path?.split('/').at(-1)).not.toContain('.');
    }
  });
});
