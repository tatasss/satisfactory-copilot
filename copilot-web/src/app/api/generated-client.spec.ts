import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from './api.config';
import { itemsResource, planResource } from './generated/@angular/common.gen';
import type { ItemDto, PlanRequestDto } from './generated';

// Garde-fou D-29 : le client généré par @hey-api/openapi-ts fonctionne avec l'Angular installé.
describe('client HTTP généré', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lit les items par un httpResource généré', async () => {
    const items = TestBed.runInInjectionContext(() => itemsResource(() => ({})));
    TestBed.tick();

    const item: ItemDto = { id: 'Desc_Plastic_C', name: 'Plastique', form: 'SOLID' };
    http.expectOne({ method: 'GET', url: '/api/items' }).flush([item]);
    await TestBed.inject(ApplicationRef).whenStable();

    expect(items.value()).toEqual([item]);
  });

  it('n’envoie aucune requête tant que les options valent undefined', () => {
    TestBed.runInInjectionContext(() => planResource(() => undefined));
    TestBed.tick();

    http.expectNone('/api/plans');
  });

  it('envoie le plan en POST avec le corps donné', () => {
    const body: PlanRequestDto = { targets: [{ itemId: 'Desc_Computer_C', ratePerMinute: 5 }] };
    TestBed.runInInjectionContext(() => planResource(() => ({ body })));
    TestBed.tick();

    const request = http.expectOne({ method: 'POST', url: '/api/plans' });
    expect(request.request.body).toEqual(body);
    request.flush(null);
  });
});
