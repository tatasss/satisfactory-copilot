import { frenchPaginatorIntl } from './french-paginator-intl';

describe('frenchPaginatorIntl', () => {
  const intl = frenchPaginatorIntl();

  it('écrit la plage affichée « 1 – 15 sur 48 »', () => {
    expect(intl.getRangeLabel(0, 15, 48)).toBe('1 – 15 sur 48');
    expect(intl.getRangeLabel(3, 15, 48)).toBe('46 – 48 sur 48');
  });

  it('écrit « 0 sur 0 » quand il n’y a rien', () => {
    expect(intl.getRangeLabel(0, 15, 0)).toBe('0 sur 0');
  });

  it('traduit les libellés des boutons', () => {
    expect([
      intl.itemsPerPageLabel,
      intl.firstPageLabel,
      intl.previousPageLabel,
      intl.nextPageLabel,
      intl.lastPageLabel,
    ]).toEqual(['Lignes par page', 'Première page', 'Page précédente', 'Page suivante', 'Dernière page']);
  });
});
