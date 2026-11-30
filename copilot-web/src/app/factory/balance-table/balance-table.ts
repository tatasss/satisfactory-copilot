import {
  ApplicationRef,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatInput } from '@angular/material/input';
import { MatPaginator, MatPaginatorIntl, type PageEvent } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';

import type { FactoryItemBalanceDto } from '../../api/generated';
import { formatSigned } from '../../shared/format/factory-format';
import { rateUnit } from '../../shared/format/format';
import { filterByName } from '../../shared/format/search';
import { type ItemInfos, itemName, itemRate } from '../item-infos';
import { frenchPaginatorIntl } from './french-paginator-intl';
import { DEFAULT_ROWS_PER_PAGE, rowsPerPage } from './rows-per-page';

const MINUS_SIGN = '−';

interface BalanceRow {
  readonly id: string;
  readonly name: string;
  readonly produced: string;
  readonly consumed: string;
  readonly net: string;
  /** Net négatif d'un item dont la production est connue : l'item se vide. */
  readonly negative: boolean;
  readonly unknown: boolean;
}

/** Texte de la production d'une ressource extraite : sa pureté n'est pas dans la sauvegarde (D-117). */
const UNKNOWN_PRODUCTION = 'inconnue';

/** Hauteur d'un paginateur Material, réservée même quand il est masqué (une seule page) ou pas encore rendu. */
const PAGINATOR_HEIGHT = 56;

/**
 * Bloc 1 de « Mon usine » : bilan par item au débit réel, dans l'ordre du serveur (les items qui se vident en tête,
 * D-115). Un extracteur hors eau n'a pas de production lue : « inconnue », et le net n'est qu'un minimum. Une recherche
 * filtre par nom d'item ; le tableau est paginé, et le nombre de lignes par page suit la hauteur que la section laisse
 * au tableau, pour que le bilan se lise sans barre de défilement.
 */
@Component({
  selector: 'app-balance-table',
  imports: [MatFormField, MatInput, MatLabel, MatPaginator, MatTableModule],
  providers: [{ provide: MatPaginatorIntl, useFactory: frenchPaginatorIntl }],
  templateUrl: './balance-table.html',
  styleUrl: './balance-table.scss',
})
export class BalanceTable {
  readonly balance = input.required<readonly FactoryItemBalanceDto[]>();
  readonly items = input.required<ItemInfos>();

  protected readonly columns = ['item', 'produced', 'consumed', 'net'];

  protected readonly rows = computed<BalanceRow[]>(() => {
    const items = this.items();
    return this.balance().map(line => {
      // Le net signé garde l'unité de l'item : « −2,5 /min », « +5 m³/min ».
      const signedNet = `${formatSigned(line.netPerMinute)} ${rateUnit(items.get(line.itemId)?.form ?? 'SOLID')}`;
      return {
        id: line.itemId,
        name: itemName(items, line.itemId),
        produced: line.productionUnknown ? UNKNOWN_PRODUCTION : itemRate(items, line.itemId, line.producedPerMinute),
        consumed: itemRate(items, line.itemId, line.consumedPerMinute),
        net: line.productionUnknown ? `≥ ${signedNet}` : signedNet,
        negative: formatSigned(line.netPerMinute).startsWith(MINUS_SIGN) && !line.productionUnknown,
        unknown: line.productionUnknown,
      };
    });
  });

  protected readonly hasUnknown = computed(() => this.rows().some(row => row.unknown));

  protected readonly query = signal('');
  protected readonly pageSize = signal(DEFAULT_ROWS_PER_PAGE);
  private readonly requestedPage = signal(0);

  /** Items dont le nom (ou l'id, à défaut de nom) contient la recherche, dans l'ordre du serveur. */
  protected readonly matches = computed(() => filterByName(this.rows(), this.query()));

  /** Page affichée, ramenée à la dernière quand un nouveau bilan est plus court. */
  protected readonly pageIndex = computed(() =>
    Math.min(this.requestedPage(), Math.max(0, Math.ceil(this.matches().length / this.pageSize()) - 1)),
  );

  protected readonly pageRows = computed(() => {
    const start = this.pageIndex() * this.pageSize();
    return this.matches().slice(start, start + this.pageSize());
  });

  protected readonly resultCount = computed(() => {
    const count = this.matches().length;
    return `${count} ${count > 1 ? 'items' : 'item'}`;
  });

  /** Place que la section laisse au tableau et à son paginateur : c'est elle que l'on mesure. */
  private readonly area = viewChild<ElementRef<HTMLElement>>('area');

  private readonly application = inject(ApplicationRef);

  /** Taille et page d'avant l'impression, rendues après ; `undefined` hors impression. */
  private beforePrinting: { readonly size: number; readonly page: number } | undefined;

  constructor() {
    const destroyRef = inject(DestroyRef);
    window.addEventListener('beforeprint', this.beforePrint);
    window.addEventListener('afterprint', this.afterPrint);
    destroyRef.onDestroy(() => {
      window.removeEventListener('beforeprint', this.beforePrint);
      window.removeEventListener('afterprint', this.afterPrint);
    });
    effect(onCleanup => {
      const area = this.area()?.nativeElement;
      if (!area || typeof ResizeObserver === 'undefined') {
        return;
      }
      const observer = new ResizeObserver(() => this.fit(area));
      observer.observe(area);
      onCleanup(() => observer.disconnect());
    });
  }

  /** Impression : toutes les lignes filtrées sur une seule page, rendues tout de suite car l'impression n'attend pas. */
  private readonly beforePrint = (): void => {
    if (this.beforePrinting) {
      return;
    }
    this.beforePrinting = { size: this.pageSize(), page: this.pageIndex() };
    this.pageSize.set(Math.max(1, this.matches().length));
    this.requestedPage.set(0);
    this.application.tick();
  };

  private readonly afterPrint = (): void => {
    const before = this.beforePrinting;
    if (!before) {
      return;
    }
    this.beforePrinting = undefined;
    this.pageSize.set(before.size);
    this.requestedPage.set(before.page);
  };

  protected search(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
    this.requestedPage.set(0);
  }

  protected changePage(event: PageEvent): void {
    this.requestedPage.set(event.pageIndex);
  }

  /** Recalcule les lignes par page ; la première ligne visible reste sur la page affichée. */
  private fit(area: HTMLElement): void {
    if (this.beforePrinting) {
      return;
    }
    const height = (selector: string) => area.querySelector<HTMLElement>(selector)?.offsetHeight ?? 0;
    // Bordure du tableau et barre de défilement horizontale éventuelle : de la place que les lignes n'ont pas.
    const scroller = area.querySelector<HTMLElement>('.scroller');
    const frame = scroller ? scroller.offsetHeight - scroller.clientHeight : 0;
    const size = rowsPerPage(
      area.clientHeight - frame,
      height('thead tr'),
      height('mat-paginator') || PAGINATOR_HEIGHT,
      height('tbody tr'),
    );
    const firstRow = this.pageIndex() * this.pageSize();
    this.pageSize.set(size);
    this.requestedPage.set(Math.floor(firstRow / size));
  }
}
