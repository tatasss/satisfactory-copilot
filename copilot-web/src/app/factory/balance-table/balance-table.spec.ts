import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatPaginatorHarness } from '@angular/material/paginator/testing';
import { MatTableHarness } from '@angular/material/table/testing';

import type { FactoryItemBalanceDto } from '../../api/generated';
import { FACTORY_REPORT, ITEMS } from '../../testing/samples';
import { itemInfos } from '../item-infos';
import { visibleText } from '../test-helpers';
import { BalanceTable } from './balance-table';
import { rowsPerPage } from './rows-per-page';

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

  it('affiche « inconnue » pour la production d’un extracteur, sans valeur fausse, avec sa note dans la barre (D-117)', async () => {
    const { table, element } = await render();
    const row = (await table.getRows())[1];

    expect(await row.getCellTextByColumnName()).toEqual({
      item: 'Minerai de cuivre',
      produced: 'inconnue',
      consumed: '120 /min',
      net: '≥ −120 /min',
    });
    expect(visibleText(element.querySelector('.note'))).toContain('pureté des nœuds n’est pas lue');
    expect(element.querySelector('.toolbar .intro .note')).not.toBeNull();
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

  describe('recherche', () => {
    const search = async (fixture: ReturnType<typeof mount>, text: string) => {
      const input = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatInputHarness);
      await input.setValue(text);
    };
    const names = async (fixture: ReturnType<typeof mount>) => {
      const table = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatTableHarness);
      return (await table.getCellTextByColumnName())['item']?.text ?? [];
    };
    const resultCount = (fixture: ReturnType<typeof mount>) =>
      visibleText((fixture.nativeElement as HTMLElement).querySelector('[role="status"]'));

    it('propose un champ « Rechercher un item »', () => {
      const element: HTMLElement = mount(FACTORY_REPORT.balance).nativeElement;

      expect(element.querySelector('mat-label')).toBeNull();
      const input = element.querySelector('input');
      expect(input?.getAttribute('placeholder')).toBe('Rechercher un item');
      expect(input?.getAttribute('aria-label')).toBe('Rechercher un item');
    });

    it('filtre sur le nom sans tenir compte des accents ni de la casse', async () => {
      const fixture = mount(FACTORY_REPORT.balance);

      await search(fixture, 'PETROLE');

      expect(await names(fixture)).toEqual(['Pétrole brut']);
    });

    it('garde l’ordre du serveur parmi les items trouvés', async () => {
      const fixture = mount(FACTORY_REPORT.balance);

      await search(fixture, 'r');

      expect(await names(fixture)).toEqual(['Pétrole brut', 'Minerai de cuivre', 'Circuit imprimé', 'Ordinateur']);
    });

    it('cherche aussi dans l’id d’un item que le catalogue ne connaît pas', async () => {
      const fixture = mount(FACTORY_REPORT.balance, []);

      await search(fixture, 'circuitboard');

      expect(await names(fixture)).toEqual(['Desc_CircuitBoard_C']);
    });

    it('annonce le nombre de résultats dans une région role="status"', async () => {
      const fixture = mount(FACTORY_REPORT.balance);
      expect(resultCount(fixture)).toBe('5 items');

      await search(fixture, 'petrole');
      expect(resultCount(fixture)).toBe('1 item');

      await search(fixture, 'zzz');
      expect(resultCount(fixture)).toBe('0 item');
    });

    it('dit quand aucun item ne correspond, sans tableau', async () => {
      const fixture = mount(FACTORY_REPORT.balance);

      await search(fixture, ' zzz ');
      const element: HTMLElement = fixture.nativeElement;

      expect(element.querySelector('table')).toBeNull();
      expect(visibleText(element.querySelector('.empty'))).toBe('Aucun item ne correspond à « zzz ».');
    });

    it('revient au tableau complet quand on vide le champ', async () => {
      const fixture = mount(FACTORY_REPORT.balance);

      await search(fixture, 'zzz');
      await search(fixture, '');

      expect(await names(fixture)).toHaveLength(5);
    });
  });

  describe('pagination', () => {
    const lines = (count: number): FactoryItemBalanceDto[] =>
      Array.from({ length: count }, (_, index) => ({
        ...FACTORY_REPORT.balance[2],
        itemId: `Desc_Item${String(index + 1).padStart(2, '0')}_C`,
      }));

    const paginator = (fixture: ReturnType<typeof mount>) =>
      TestbedHarnessEnvironment.loader(fixture).getHarness(MatPaginatorHarness);
    const names = async (fixture: ReturnType<typeof mount>) => {
      const table = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatTableHarness);
      return (await table.getCellTextByColumnName())['item']?.text ?? [];
    };

    it('affiche 15 lignes par page tant que la hauteur n’est pas mesurée, avec un libellé en français', async () => {
      const fixture = mount(lines(40));
      const bar = await paginator(fixture);

      expect(await names(fixture)).toHaveLength(15);
      expect(await bar.getRangeLabel()).toBe('1 – 15 sur 40');
    });

    it('passe à la page suivante et revient', async () => {
      const fixture = mount(lines(40));
      const bar = await paginator(fixture);

      await bar.goToNextPage();
      expect(await bar.getRangeLabel()).toBe('16 – 30 sur 40');
      expect((await names(fixture))[0]).toBe('Desc_Item16_C');

      await bar.goToPreviousPage();
      expect(await bar.getRangeLabel()).toBe('1 – 15 sur 40');
    });

    it('nomme en français les boutons du paginateur, sans choix de taille de page', () => {
      const element: HTMLElement = mount(lines(40)).nativeElement;
      const label = (selector: string) => element.querySelector(selector)?.getAttribute('aria-label');

      expect(label('.mat-mdc-paginator-navigation-first')).toBe('Première page');
      expect(label('.mat-mdc-paginator-navigation-previous')).toBe('Page précédente');
      expect(label('.mat-mdc-paginator-navigation-next')).toBe('Page suivante');
      expect(label('.mat-mdc-paginator-navigation-last')).toBe('Dernière page');
      expect(element.querySelector('mat-select')).toBeNull();
    });

    it('n’affiche pas le paginateur quand tout tient sur une page', () => {
      expect(mount(lines(15)).nativeElement.querySelector('mat-paginator')).toBeNull();
      expect(mount(FACTORY_REPORT.balance).nativeElement.querySelector('mat-paginator')).toBeNull();
    });

    it('revient à la première page quand le filtre change', async () => {
      const fixture = mount(lines(40));
      const bar = await paginator(fixture);
      await bar.goToNextPage();

      await (await TestbedHarnessEnvironment.loader(fixture).getHarness(MatInputHarness)).setValue('item');

      expect(await bar.getRangeLabel()).toBe('1 – 15 sur 40');
    });

    it('masque le paginateur quand le filtre ramène les résultats sur une page', async () => {
      const fixture = mount(lines(40));

      await (await TestbedHarnessEnvironment.loader(fixture).getHarness(MatInputHarness)).setValue('item1');

      expect(fixture.nativeElement.querySelector('mat-paginator')).toBeNull();
      expect(await names(fixture)).toHaveLength(10);
    });

    describe('impression', () => {
      it('affiche tous les items filtrés avant l’impression, puis rend la page d’avant', async () => {
        const fixture = mount(lines(40));
        const bar = await paginator(fixture);
        await bar.goToNextPage();

        window.dispatchEvent(new Event('beforeprint'));
        expect(await names(fixture)).toHaveLength(40);
        expect(fixture.nativeElement.querySelector('mat-paginator')).toBeNull();

        window.dispatchEvent(new Event('afterprint'));
        fixture.detectChanges();
        expect(await bar.getRangeLabel()).toBe('16 – 30 sur 40');
      });

      it('n’imprime que les items filtrés', async () => {
        const fixture = mount(lines(40));
        await (await TestbedHarnessEnvironment.loader(fixture).getHarness(MatInputHarness)).setValue('item1');

        window.dispatchEvent(new Event('beforeprint'));

        expect(await names(fixture)).toHaveLength(10);
        window.dispatchEvent(new Event('afterprint'));
      });

      it('ne réécoute plus l’impression une fois détruit', async () => {
        const fixture = mount(lines(40));
        fixture.destroy();

        window.dispatchEvent(new Event('beforeprint'));

        expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(0);
      });
    });

    describe('selon la hauteur', () => {
      interface Observed {
        readonly callback: ResizeObserverCallback;
        readonly observed: Element[];
      }
      let observers: Observed[];

      beforeEach(() => {
        observers = [];
        vi.stubGlobal(
          'ResizeObserver',
          class {
            private readonly entry: Observed;
            constructor(callback: ResizeObserverCallback) {
              this.entry = { callback, observed: [] };
              observers.push(this.entry);
            }
            observe(element: Element) {
              this.entry.observed.push(element);
            }
            unobserve() {
              // Rien à faire : la doublure ne suit que ce qu'on lui notifie.
            }
            disconnect() {
              // Idem.
            }
          },
        );
      });

      afterEach(() => vi.unstubAllGlobals());

      /** jsdom ne mesure rien : on pose les hauteurs que le navigateur donnerait, puis on notifie l'observateur. */
      const resize = (fixture: ReturnType<typeof mount>, areaHeight: number, frame = 0) => {
        const element: HTMLElement = fixture.nativeElement;
        const height = (selector: string, value: number) =>
          Object.defineProperty(element.querySelector(selector)!, 'offsetHeight', { value, configurable: true });
        Object.defineProperty(element.querySelector('.area')!, 'clientHeight', { value: areaHeight, configurable: true });
        // Bordure et barre de défilement horizontale du tableau : ce que `offsetHeight` compte de plus que `clientHeight`.
        const scroller = element.querySelector('.scroller')!;
        Object.defineProperty(scroller, 'offsetHeight', { value: 300 + frame, configurable: true });
        Object.defineProperty(scroller, 'clientHeight', { value: 300, configurable: true });
        height('thead tr', 56);
        height('tbody tr', 52);
        height('mat-paginator', 56);
        for (const { callback } of observers) {
          callback([], {} as ResizeObserver);
        }
        fixture.detectChanges();
      };

      it('observe la place disponible du tableau', () => {
        const fixture = mount(lines(40));

        const area = fixture.nativeElement.querySelector('.area');

        expect(observers.filter(({ observed }) => observed.includes(area))).toHaveLength(1);
      });

      it('règle le nombre de lignes par page sur la hauteur mesurée', async () => {
        const fixture = mount(lines(40));

        resize(fixture, 600);

        expect(rowsPerPage(600, 56, 56, 52)).toBe(9);
        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 9 sur 40');
      });

      it('retire du tableau sa bordure et sa barre de défilement horizontale, pour qu’il n’ait pas de barre verticale', async () => {
        const fixture = mount(lines(40));

        // 590 px donneraient 9 lignes ; les 17 px de cadre (2 de bordure, 15 de barre) n'en laissent que 8.
        resize(fixture, 590, 17);

        expect(rowsPerPage(590, 56, 56, 52)).toBe(9);
        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 8 sur 40');
      });

      it('garde la première ligne visible sur la page quand la taille change', async () => {
        const fixture = mount(lines(40));
        const bar = await paginator(fixture);
        await bar.goToNextPage();
        expect(await bar.getRangeLabel()).toBe('16 – 30 sur 40');

        resize(fixture, 600);

        // La ligne 16 (index 15) est sur la page de 9 lignes qui va de 10 à 18.
        expect(await bar.getRangeLabel()).toBe('10 – 18 sur 40');
      });

      it('retrouve la même première ligne à la réouverture, quelles que soient les hauteurs traversées entre-temps', async () => {
        const fixture = mount(lines(40));
        const bar = await paginator(fixture);
        await bar.goToNextPage();
        await bar.goToNextPage();
        resize(fixture, 600);
        const before = await bar.getRangeLabel();

        // Fermeture, puis les hauteurs intermédiaires de l'animation d'ouverture.
        resize(fixture, 0);
        resize(fixture, 150);
        resize(fixture, 400);
        resize(fixture, 250);
        resize(fixture, 600);

        expect(before).toBe('28 – 36 sur 40');
        expect(await bar.getRangeLabel()).toBe(before);
      });

      it('reprend l’ancrage au dernier changement de page demandé, et le remet à zéro avec une recherche', async () => {
        const fixture = mount(lines(40));
        const bar = await paginator(fixture);
        resize(fixture, 600);
        await bar.goToNextPage();
        expect(await bar.getRangeLabel()).toBe('10 – 18 sur 40');

        resize(fixture, 400);
        expect(await bar.getRangeLabel()).toBe('6 – 10 sur 40');

        await (await TestbedHarnessEnvironment.loader(fixture).getHarness(MatInputHarness)).setValue('item');
        resize(fixture, 600);
        expect(await bar.getRangeLabel()).toBe('1 – 9 sur 40');
      });

      it('ne touche pas à la taille de page pendant l’impression', async () => {
        const fixture = mount(lines(40));
        resize(fixture, 600);

        window.dispatchEvent(new Event('beforeprint'));
        for (const { callback } of observers) {
          callback([], {} as ResizeObserver);
        }
        fixture.detectChanges();

        expect(await names(fixture)).toHaveLength(40);
        window.dispatchEvent(new Event('afterprint'));
        fixture.detectChanges();
        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 9 sur 40');
      });

      it('garde la taille de page d’avant quand le panneau se replie (hauteur nulle), au lieu de retomber à 15', async () => {
        const fixture = mount(lines(40));
        resize(fixture, 600);

        resize(fixture, 0);

        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 9 sur 40');
      });

      it('recalcule à la réouverture du panneau, avec la nouvelle hauteur', async () => {
        const fixture = mount(lines(40));
        resize(fixture, 600);
        resize(fixture, 0);

        resize(fixture, 400);

        expect(rowsPerPage(400, 56, 56, 52)).toBe(5);
        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 5 sur 40');
      });

      it('retombe sur 15 lignes si ResizeObserver n’existe pas', async () => {
        vi.stubGlobal('ResizeObserver', undefined);

        const fixture = mount(lines(40));

        expect(await (await paginator(fixture)).getRangeLabel()).toBe('1 – 15 sur 40');
      });
    });
  });
});
