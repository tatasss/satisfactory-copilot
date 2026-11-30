import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatTableHarness } from '@angular/material/table/testing';

import type { FactoryItemBalanceDto } from '../../api/generated';
import { FACTORY_REPORT, ITEMS } from '../../testing/samples';
import { itemInfos } from '../item-infos';
import { visibleText } from '../test-helpers';
import { BalanceTable } from './balance-table';

describe('BalanceTable', () => {
  const mount = (balance: FactoryItemBalanceDto[], items = ITEMS) => {
    const fixture = TestBed.createComponent(BalanceTable);
    fixture.componentRef.setInput('balance', balance);
    fixture.componentRef.setInput('items', itemInfos(items));
    fixture.detectChanges();
    return fixture;
  };

  const render = async (balance: FactoryItemBalanceDto[] = FACTORY_REPORT.balance, items = ITEMS) => {
    const fixture = mount(balance, items);
    const table = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatTableHarness);
    return { element: fixture.nativeElement as HTMLElement, table };
  };

  it('affiche une ligne par item, dans l’ordre du serveur, avec le nom du catalogue', async () => {
    const { table } = await render();

    expect(await table.getCellTextByColumnName()).toMatchObject({
      item: { text: ['Pétrole brut', 'Minerai de cuivre', 'Circuit imprimé', 'Plastique', 'Ordinateur'] },
    });
    const headers = await table.getHeaderRows();
    expect(headers.length).toBe(1);
    expect(await headers[0].getCellTextByColumnName()).toEqual({
      item: 'Item',
      produced: 'Produit',
      consumed: 'Consommé',
      net: 'Net',
    });
  });

  it('écrit les débits par minute, en m³/min pour un fluide, et signe le net', async () => {
    const { table } = await render();
    const rows = await table.getRows();

    expect(await rows[2].getCellTextByColumnName()).toEqual({
      item: 'Circuit imprimé',
      produced: '17,5 /min',
      consumed: '20 /min',
      net: '−2,5 /min',
    });
    expect(await rows[3].getCellTextByColumnName()).toMatchObject({ net: '0 /min' });
    expect(await rows[4].getCellTextByColumnName()).toMatchObject({ net: '+5 /min' });
    expect(await rows[0].getCellTextByColumnName()).toMatchObject({ consumed: '240 m³/min' });
  });

  it('colore en erreur le net négatif d’un item connu, et lui seul', async () => {
    const { element } = await render();
    const negatives = [...element.querySelectorAll('td.negative')].map(cell => visibleText(cell));

    expect(negatives).toEqual(['−2,5 /min']);
  });

  it('ne colore pas en erreur un net négatif qui s’affiche « 0 »', async () => {
    const [line] = FACTORY_REPORT.balance;
    const { element } = await render([{ ...line, itemId: 'Desc_Plastic_C', productionUnknown: false, netPerMinute: -0.004 }]);

    expect(visibleText(element.querySelector('tbody td:last-child'))).toBe('0 /min');
    expect(element.querySelector('td.negative')).toBeNull();
  });

  it('affiche « inconnue » pour la production d’un extracteur, sans valeur fausse, avec sa note (D-117)', async () => {
    const { table, element } = await render();
    const row = (await table.getRows())[1];

    expect(await row.getCellTextByColumnName()).toEqual({
      item: 'Minerai de cuivre',
      produced: 'inconnue',
      consumed: '120 /min',
      net: '≥ −120 /min',
    });
    expect(visibleText(element.querySelector('.note'))).toContain('pureté des nœuds n’est pas lue');
  });

  it('n’affiche pas la note quand toutes les productions sont connues', async () => {
    const { element } = await render(FACTORY_REPORT.balance.filter(line => !line.productionUnknown));

    expect(element.querySelector('.note')).toBeNull();
  });

  it('retombe sur l’id d’un item que le catalogue ne connaît pas', async () => {
    const { table } = await render(FACTORY_REPORT.balance.slice(2, 3), []);

    expect(await (await table.getRows())[0].getCellTextByColumnName()).toMatchObject({
      item: 'Desc_CircuitBoard_C',
      produced: '17,5 /min',
    });
  });

  it('dit qu’il n’y a rien à bilanter quand aucune machine n’est mesurée', () => {
    const element: HTMLElement = mount([]).nativeElement;

    expect(element.querySelector('table')).toBeNull();
    expect(visibleText(element)).toBe('Aucune machine mesurée : le bilan est vide.');
  });
});
