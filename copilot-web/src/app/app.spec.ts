import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { provideApi } from './api/api.config';
import { App } from './app';
import { routes } from './app.routes';
import { ALTERNATES, ITEMS, MAM_RESEARCH, RESOURCES } from './testing/samples';

describe('App', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter(routes), provideApi(), provideHttpClientTesting()] });
  });

  it('affiche la barre du haut', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).match(() => true).forEach(request => request.flush([]));
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('app-top-bar')).not.toBeNull();
  });

  it('donne le focus au contenu à chaque navigation, sauf la première', async () => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    fixture.detectChanges();
    const main: HTMLElement = fixture.nativeElement.querySelector('main');
    expect(main.getAttribute('tabindex')).toBe('-1');

    await router.navigateByUrl('/usine');
    expect(document.activeElement).not.toBe(main);

    await router.navigateByUrl('/');
    expect(document.activeElement).toBe(main);
  });

  it('ouvre le planificateur à la racine', async () => {
    const harness = await RouterTestingHarness.create();
    const http = TestBed.inject(HttpTestingController);
    const pending = harness.navigateByUrl('/');
    await new Promise(resolve => setTimeout(resolve));
    http.match('/api/items').forEach(request => request.flush(ITEMS));
    http.match('/api/alternate-recipes').forEach(request => request.flush(ALTERNATES));
    http.match('/api/resources').forEach(request => request.flush(RESOURCES));
    http.match('/api/mam-research').forEach(request => request.flush(MAM_RESEARCH));
    await pending;

    expect(harness.routeNativeElement?.querySelector('app-objective-panel')).not.toBeNull();
  });
});
