// jsdom n'a pas de ResizeObserver, dont Foblex Flow a besoin pour suivre la taille des nœuds. Les tests ne vérifient
// pas la géométrie (absente de jsdom) : une doublure inerte suffit.
class InertResizeObserver implements ResizeObserver {
  observe(): void {
    // Rien à observer : jsdom ne calcule aucune taille.
  }

  unobserve(): void {
    // Idem.
  }

  disconnect(): void {
    // Idem.
  }
}

globalThis.ResizeObserver ??= InertResizeObserver;
