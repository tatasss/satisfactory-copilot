import { DomSanitizer } from '@angular/platform-browser';
import { TestBed } from '@angular/core/testing';
import { SecurityContext } from '@angular/core';

import { renderMarkdown } from './markdown';
import { MarkdownPipe } from './markdown.pipe';

/** Ce que `[innerHTML]` affiche : le HTML rendu, passé par l'assainisseur d'Angular. */
function sanitized(markdown: string): string {
  return TestBed.inject(DomSanitizer).sanitize(SecurityContext.HTML, renderMarkdown(markdown)) ?? '';
}

describe('renderMarkdown', () => {
  it('rend le markdown courant en html', () => {
    const html = renderMarkdown('# Titre\n\nUn **gras**, un `code` et :\n\n- un\n- deux\n');

    expect(html).toContain('<h1>Titre</h1>');
    expect(html).toContain('<strong>gras</strong>');
    expect(html).toContain('<code>code</code>');
    expect(html).toContain('<li>deux</li>');
  });

  it('échappe le html brut écrit par le modèle', () => {
    const html = renderMarkdown('Avant <script>alert(1)</script> après\n\n<img src=x onerror=alert(1)>\n\n<div>bloc</div>');

    expect(html).not.toContain('<script');
    expect(html).not.toContain('<img');
    expect(html).not.toContain('<div>');
    expect(html).toContain('&lt;script&gt;alert(1)&lt;/script&gt;');
    expect(html).toContain('&lt;img src=x onerror=alert(1)&gt;');
  });

  it('garde les liens http et https et les ouvre dans un autre onglet', () => {
    const html = renderMarkdown('[wiki](https://satisfactory.wiki.gg/) et [local](http://localhost:8080/x)');

    expect(html).toContain('<a target="_blank" rel="noopener noreferrer" href="https://satisfactory.wiki.gg/">wiki</a>');
    expect(html).toContain('href="http://localhost:8080/x"');
  });

  it.each(['javascript:alert(1)', 'JavaScript:alert(1)', ' javascript:alert(1)', 'data:text/html,x', 'mailto:a@b.c', '/relatif', '#ancre'])(
    'rend le texte seul pour le lien %s',
    href => {
      const html = renderMarkdown(`[**texte**](<${href}>)`);

      expect(html).not.toContain('<a');
      expect(html).not.toContain('href');
      expect(html).toContain('<strong>texte</strong>');
    },
  );

  it('rend le texte alternatif d’une image sans la charger', () => {
    const html = renderMarkdown('![schéma](https://exemple.test/a.png)');

    expect(html).not.toContain('<img');
    expect(html).toContain('schéma');
  });

  it('enveloppe un tableau dans un conteneur défilant et focalisable', () => {
    const html = renderMarkdown('| Item | Débit |\n|---|---|\n| Fer | 30 |\n');

    expect(html).toContain('<div class="md-table" tabindex="0" role="region" aria-label="Tableau"><table>');
    expect(html).toMatch(/<\/table>\s*<\/div>/);
    expect(html).toContain('<td>Fer</td>');
  });

  it('garde tabindex, role et aria-label du tableau après l’assainissement d’Angular', () => {
    const html = sanitized('| Item | Débit |\n|---|---|\n| Fer | 30 |\n');

    expect(html).toContain('tabindex="0"');
    expect(html).toContain('role="region"');
    expect(html).toContain('aria-label="Tableau"');
    expect(html).toContain('class="md-table"');
    expect(html).toContain('<table>');
  });

  it('garde target et rel des liens après l’assainissement d’Angular', () => {
    const html = sanitized('[wiki](https://satisfactory.wiki.gg/)');

    expect(html).toContain('target="_blank"');
    expect(html).toContain('rel="noopener noreferrer"');
  });

  it('tolère un markdown coupé en cours de flux', () => {
    expect(() => renderMarkdown('Voici\n\n```json\n{"a": 1')).not.toThrow();
    expect(renderMarkdown('Voici\n\n```json\n{"a": 1')).toContain('<pre>');
    expect(renderMarkdown('| a | b |\n|---')).toContain('a');
  });

  it('rend une chaîne vide pour un texte vide', () => {
    expect(renderMarkdown('')).toBe('');
  });
});

describe('MarkdownPipe', () => {
  it('rend le même html que renderMarkdown', () => {
    expect(new MarkdownPipe().transform('**a**')).toBe(renderMarkdown('**a**'));
  });
});
