import { type LabelMeasure, estimateLabelWidth } from '../plan-layout';

/** Mesure des libellés de liens, et police CSS qu'elle utilise (pour `document.fonts`). */
export interface LabelMeasurer {
  readonly font: string;
  readonly measure: LabelMeasure;
}

/**
 * Mesure réelle des libellés de liens (D-90) : la police est lue sur le style calculé d'une sonde `.edge-label`, le
 * SCSS restant la seule source du style, et le texte est mesuré par `measureText` d'un canvas, plus l'espacement des
 * lettres. Les largeurs sont gardées par libellé. Sans contexte 2D (jsdom, canvas refusé), ou pour une sonde hors du
 * document, dont le style calculé est vide, l'estimation de `plan-layout` sert de repli (police vide).
 */
export function createLabelMeasure(probe: HTMLElement): LabelMeasurer {
  if (!probe.isConnected) {
    return { font: '', measure: estimateLabelWidth };
  }
  const style = getComputedStyle(probe);
  const font = [style.fontStyle, style.fontWeight, style.fontSize, style.fontFamily].filter(Boolean).join(' ');
  // `normal` donne NaN : pas d'espacement ajouté.
  const spacing = Number.parseFloat(style.letterSpacing) || 0;
  const context = context2d();
  if (!context) {
    // Police vide : sans mesure réelle, la charger ne changerait aucune largeur.
    return { font: '', measure: estimateLabelWidth };
  }
  const widths = new Map<string, number>();
  return {
    font,
    measure: (label) => {
      let width = widths.get(label);
      if (width === undefined) {
        context.font = font;
        width = context.measureText(label).width + [...label].length * spacing;
        widths.set(label, width);
      }
      return width;
    },
  };
}

function context2d(): CanvasRenderingContext2D | null {
  try {
    return document.createElement('canvas').getContext('2d');
  } catch {
    return null;
  }
}
