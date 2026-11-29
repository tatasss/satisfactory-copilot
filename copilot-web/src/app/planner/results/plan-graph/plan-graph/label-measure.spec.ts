import { afterEach, describe, expect, it, vi } from 'vitest';

import { createLabelMeasure } from './label-measure';

/** Sonde dont le style calculé est celui d'un libellé de lien. */
function probe(style: Partial<Record<'fontStyle' | 'fontWeight' | 'fontSize' | 'fontFamily' | 'letterSpacing', string>>) {
  const element = document.createElement('span');
  Object.assign(element.style, style);
  document.body.append(element);
  return element;
}

/** Doublure du contexte 2D : 6 px par caractère, police retenue à chaque mesure. */
function stubCanvas() {
  const fonts: string[] = [];
  const context = {
    font: '',
    measureText: vi.fn((text: string) => {
      fonts.push(context.font);
      return { width: text.length * 6 } as TextMetrics;
    }),
  };
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(context as unknown as CanvasRenderingContext2D);
  return { context, fonts };
}

describe('createLabelMeasure (D-90)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    document.body.replaceChildren();
  });

  it('mesure le texte avec la police calculée de la sonde', () => {
    const { fonts } = stubCanvas();
    const measurer = createLabelMeasure(
      probe({ fontStyle: 'normal', fontWeight: '500', fontSize: '11px', fontFamily: 'RobotoMono, monospace' }),
    );

    expect(measurer.measure('120/min')).toBe(42);
    expect(measurer.font).toBe('normal 500 11px RobotoMono, monospace');
    expect(fonts).toEqual([measurer.font]);
  });

  it("ajoute l'espacement des lettres à chaque caractère", () => {
    stubCanvas();
    const measurer = createLabelMeasure(probe({ fontSize: '11px', fontFamily: 'monospace', letterSpacing: '0.5px' }));

    expect(measurer.measure('abcd')).toBe(4 * 6 + 4 * 0.5);
  });

  it("compte un caractère hors du plan de base pour un seul caractère d'espacement", () => {
    stubCanvas();
    const measurer = createLabelMeasure(probe({ fontSize: '11px', fontFamily: 'monospace', letterSpacing: '1px' }));

    expect(measurer.measure('a😀') - measurer.measure('a')).toBeCloseTo(12 + 1);
  });

  it('ne mesure pas deux fois le même libellé', () => {
    const { context } = stubCanvas();
    const measurer = createLabelMeasure(probe({ fontSize: '11px', fontFamily: 'monospace' }));

    measurer.measure('Plastique · 20/min');
    measurer.measure('Plastique · 20/min');

    expect(context.measureText).toHaveBeenCalledTimes(1);
  });

  it("revient à l'estimation de 7 px par caractère, sans police à charger, sans contexte 2D", () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
    const measurer = createLabelMeasure(probe({ fontSize: '11px', fontFamily: 'monospace' }));

    expect(measurer.measure('abc')).toBe(21);
    expect(measurer.font).toBe('');
  });

  it("revient à l'estimation, sans police, pour une sonde hors du document dont le style est inconnu", () => {
    const { context } = stubCanvas();
    const measurer = createLabelMeasure(document.createElement('span'));

    expect(measurer.measure('abc')).toBe(21);
    expect(measurer.font).toBe('');
    expect(context.measureText).not.toHaveBeenCalled();
  });

  it("revient à l'estimation quand le canvas refuse de créer un contexte", () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockImplementation(() => {
      throw new Error('refusé');
    });
    const measurer = createLabelMeasure(probe({ fontSize: '11px', fontFamily: 'monospace' }));

    expect(measurer.measure('abc')).toBe(21);
  });
});
