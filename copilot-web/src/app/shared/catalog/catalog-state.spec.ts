import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from '../../api/api.config';
import { ALTERNATES, ITEMS, MAM_RESEARCH, RESOURCES } from '../../testing/samples';
import { CatalogState } from './catalog-state';

describe('CatalogState', () => {
  let http: HttpTestingController;
  let catalog: CatalogState;

  // whenStable() attendrait la fin des requêtes ouvertes : on avance plutôt d'une macrotâche entre deux ticks.
  const settle = async () => {
    TestBed.tick();
    await new Promise(resolve => setTimeout(resolve));
    TestBed.tick();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideApi(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    catalog = TestBed.inject(CatalogState);
  });

  afterEach(() => http.verify());

  it('annonce le chargement tant que le catalogue n’est pas arrivé', async () => {
    await settle();

    expect(catalog.catalogLoading()).toBe(true);
    expect(catalog.itemsCount()).toBeUndefined();
    http.match(() => true).forEach(request => request.flush([]));
  });

  it('charge items, alternatives, ressources plafonnables et recherches du MAM, et en expose les comptes', async () => {
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();

    expect(catalog.catalogLoading()).toBe(false);
    expect(catalog.itemsCount()).toBe(ITEMS.length);
    expect(catalog.alternatesCount()).toBe(ALTERNATES.length);
    expect(catalog.resources.value()).toEqual(RESOURCES);
    expect(catalog.mamResearch.value()).toEqual(MAM_RESEARCH);
  });

  it('compte un échec des recherches du MAM comme un catalogue indisponible et les relit seules', async () => {
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(null, { status: 500, statusText: 'Server Error' });
    await settle();
    expect(catalog.catalogFailed()).toBe(true);

    catalog.retryCatalog();
    await settle();
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();

    expect(catalog.catalogFailed()).toBe(false);
  });

  it('signale un catalogue indisponible et ne relit que la lecture en erreur', async () => {
    await settle();
    http.expectOne('/api/items').flush(null, { status: 0, statusText: 'Unknown Error' });
    http.expectOne('/api/alternate-recipes').flush(ALTERNATES);
    http.expectOne('/api/resources').flush(RESOURCES);
    http.expectOne('/api/mam-research').flush(MAM_RESEARCH);
    await settle();
    expect(catalog.catalogFailed()).toBe(true);

    catalog.retryCatalog();
    await settle();
    http.expectOne('/api/items').flush(ITEMS);
    await settle();

    expect(catalog.catalogFailed()).toBe(false);
    expect(catalog.itemsCount()).toBe(ITEMS.length);
  });
});
