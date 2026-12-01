import { Marked, Renderer, type Tokens } from 'marked';

// Seul fichier de l'application qui importe `marked` (D-135) : la bibliothèque part avec l'écran lazy « Mon usine ».

const HTTP_URL = /^https?:\/\//i;

/** Échappe le texte que l'on met tel quel dans le HTML rendu. */
function escapeHtml(text: string): string {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

/**
 * Convertisseur du markdown de l'assistant (D-135). Le HTML brut du modèle n'est jamais rendu : il est échappé, donc
 * affiché comme du texte. Le résultat passe encore par l'assainisseur d'Angular (`[innerHTML]`).
 */
const marked = new Marked({
  gfm: true,
  renderer: {
    // Bloc ou balise isolée : échappé, jamais interprété.
    html: ({ text }: Tokens.HTML | Tokens.Tag) => escapeHtml(text),
    // Pas de multimédia (D-135) : une image n'est pas chargée, son texte alternatif reste.
    image: ({ text }: Tokens.Image) => escapeHtml(text),
    // Seuls les liens http(s) restent des liens, ouverts dans un autre onglet ; les autres (javascript:, data:…) n'en gardent que le texte.
    link(this: Renderer, token: Tokens.Link) {
      if (!HTTP_URL.test(token.href.trim())) {
        return this.parser.parseInline(token.tokens);
      }
      return Renderer.prototype.link.call(this, token).replace(/^<a /, '<a target="_blank" rel="noopener noreferrer" ');
    },
    // Conteneur défilant et focalisable au clavier, comme les tableaux de l'appli.
    table(this: Renderer, token: Tokens.Table) {
      const table = Renderer.prototype.table.call(this, token);
      return `<div class="md-table" tabindex="0" role="region" aria-label="Tableau">${table}</div>`;
    },
  },
});

/** Rend en HTML le markdown de l'assistant ; un texte coupé en cours de flux (bloc de code non fermé…) se rend sans erreur. */
export function renderMarkdown(text: string): string {
  return marked.parse(text, { async: false });
}
