import { formatCostLine } from './cost-line';

describe('formatCostLine', () => {
  const usage = { input: 1200, cacheRead: 34000, cacheWrite: 0, output: 560 };
  // Les espaces insécables de fr-FR sont normalisés pour la lisibilité des attentes.
  const plain = (text: string) => text.replace(new RegExp(`[${String.fromCharCode(0xa0, 0x202f)}]`, 'g'), ' ');

  it('écrit le modèle, les outils et les tokens, les nombres formatés en français', () => {
    expect(plain(formatCostLine({ modelName: 'Sonnet 5.5', toolCalls: 2, usage }))).toBe(
      'Sonnet 5.5 · 2 outils · entrée 1 200 · cache lu 34 000 · cache écrit 0 · sortie 560 tokens',
    );
  });

  it('met « outil » au singulier pour un seul appel', () => {
    expect(formatCostLine({ toolCalls: 1 })).toBe('1 outil');
  });

  it('omet le nombre d’outils quand aucun outil n’a été appelé', () => {
    expect(formatCostLine({ modelName: 'Haiku 5.5', toolCalls: 0 })).toBe('Haiku 5.5');
  });

  it('ne garde que les tokens d’une réponse interrompue qui n’a pas de modèle', () => {
    expect(plain(formatCostLine({ usage }))).toBe('entrée 1 200 · cache lu 34 000 · cache écrit 0 · sortie 560 tokens');
  });

  it('rend une chaîne vide quand il n’y a rien à dire', () => {
    expect(formatCostLine({})).toBe('');
  });
});
