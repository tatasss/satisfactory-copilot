import { Pipe, PipeTransform } from '@angular/core';

import { renderMarkdown } from './markdown';

/** Markdown de l'assistant rendu en HTML, à lier à `[innerHTML]` (assaini par Angular). Pur : seul un texte qui change est re-rendu. */
@Pipe({ name: 'markdown' })
export class MarkdownPipe implements PipeTransform {
  transform(text: string): string {
    return renderMarkdown(text);
  }
}
