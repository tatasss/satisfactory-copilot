import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';

import { COMPUTER_PLAN } from '../../../testing/samples';
import { PlanGraph } from '../plan-graph/plan-graph/plan-graph';
import { PlanView } from './plan-view';

describe('PlanView', () => {
  let fixture: ComponentFixture<PlanView>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(PlanView);
    fixture.componentRef.setInput('plan', COMPUTER_PLAN);
    fixture.componentRef.setInput('title', '10 Ordinateur(s) /min');
    await fixture.whenStable();
  });

  const graph = () => fixture.debugElement.query((node) => node.componentInstance instanceof PlanGraph)?.componentInstance as
    | PlanGraph
    | undefined;
  const showView = async (name: 'Graphe' | 'Tableau') => {
    const toggle = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonToggleHarness.with({ text: name }));
    await toggle.check();
    await fixture.whenStable();
  };

  it('garde la mini-carte masquée au passage par le Tableau (D-91)', async () => {
    graph()!.minimapHidden.set(true);

    await showView('Tableau');
    expect(graph()).toBeUndefined();
    await showView('Graphe');

    expect(graph()!.minimapHidden()).toBe(true);
  });

  it('garde l’orientation au passage par le Tableau (D-42)', async () => {
    graph()!.orientation.set('vertical');

    await showView('Tableau');
    await showView('Graphe');

    expect(graph()!.orientation()).toBe('vertical');
  });
});
