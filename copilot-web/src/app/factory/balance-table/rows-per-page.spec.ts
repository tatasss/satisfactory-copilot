import { DEFAULT_ROWS_PER_PAGE, MIN_ROWS_PER_PAGE, rowsPerPage } from './rows-per-page';

describe('rowsPerPage', () => {
  it('compte les lignes entières qui tiennent sous l’en-tête et au-dessus du paginateur', () => {
    // (600 − 56 − 56) / 52 = 9,38
    expect(rowsPerPage(600, 56, 56, 52)).toBe(9);
    expect(rowsPerPage(1000, 56, 56, 52)).toBe(17);
  });

  it('garde au moins trois lignes, même sur une place minuscule', () => {
    expect(rowsPerPage(200, 56, 56, 52)).toBe(MIN_ROWS_PER_PAGE);
    expect(rowsPerPage(50, 56, 56, 52)).toBe(MIN_ROWS_PER_PAGE);
  });

  it('retombe sur 15 lignes quand une mesure manque (pas de mise en page)', () => {
    expect(rowsPerPage(0, 56, 56, 52)).toBe(DEFAULT_ROWS_PER_PAGE);
    expect(rowsPerPage(600, 56, 56, 0)).toBe(DEFAULT_ROWS_PER_PAGE);
    expect(rowsPerPage(Number.NaN, 56, 56, 52)).toBe(DEFAULT_ROWS_PER_PAGE);
    expect(DEFAULT_ROWS_PER_PAGE).toBe(15);
  });
});
