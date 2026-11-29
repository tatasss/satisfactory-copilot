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

// jsdom n'a pas de canvas : son `getContext` signale « Not implemented » à chaque appel. La mesure des libellés
// (D-90) revient alors à l'estimation, ce qu'une doublure qui ne renvoie aucun contexte donne en silence. Les tests de
// la mesure la remplacent par `vi.spyOn`.
HTMLCanvasElement.prototype.getContext = function getContext() {
  return null;
} as HTMLCanvasElement['getContext'];
