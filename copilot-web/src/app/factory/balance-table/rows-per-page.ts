/** Lignes par page tant que la hauteur n'est pas mesurée (ou ne peut pas l'être : pas de `ResizeObserver`). */
export const DEFAULT_ROWS_PER_PAGE = 15;

/** Une page garde au moins trois lignes : sur une fenêtre très basse, c'est le tableau qui défile. */
export const MIN_ROWS_PER_PAGE = 3;

/**
 * Nombre de lignes qui tiennent dans la place disponible, une fois retirés l'en-tête du tableau et le paginateur
 * (toujours réservé, pour que la page ne change pas de taille selon qu'il s'affiche ou non). Toutes les hauteurs sont
 * en pixels ; une mesure absente ou nulle (jsdom, élément masqué) redonne `DEFAULT_ROWS_PER_PAGE`.
 */
export function rowsPerPage(
  availableHeight: number,
  headerHeight: number,
  paginatorHeight: number,
  rowHeight: number,
): number {
  if (!(availableHeight > 0) || !(rowHeight > 0)) {
    return DEFAULT_ROWS_PER_PAGE;
  }
  const rows = Math.floor((availableHeight - headerHeight - paginatorHeight) / rowHeight);
  return Math.max(MIN_ROWS_PER_PAGE, rows);
}
