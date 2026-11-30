import { Parser } from '@etothepii/satisfactory-file-parser';

import { extractSnapshot, type RawObject } from './extract-snapshot';
import type { SaveReadResult } from './save-read-result';

/** Ce que {@link readSave} attend de la bibliothèque : les niveaux de la sauvegarde, chacun avec ses objets. */
export interface ParsedSave {
  levels: Readonly<Record<string, { objects: readonly RawObject[] }>>;
}

type ParseSave = (bytes: ArrayBuffer) => ParsedSave;

const parseWithLibrary: ParseSave = bytes => Parser.ParseSave('save', bytes);

/**
 * Lit une sauvegarde et en extrait le relevé d'usine (D-114). Appelée par le worker : elle ne lève jamais, chaque
 * échec devient une raison. Ce que la bibliothèque ne sait pas lire est « pas une sauvegarde » ; une sauvegarde sans
 * gestionnaire de schematics n'a pas de progression ; toute autre erreur (extraction) est un échec.
 */
export function readSave(bytes: ArrayBuffer, parse: ParseSave = parseWithLibrary): SaveReadResult {
  let save: ParsedSave;
  try {
    save = parse(bytes);
  } catch {
    return { ok: false, reason: 'not-a-save' };
  }
  try {
    const snapshot = extractSnapshot(Object.values(save.levels).flatMap(level => level.objects));
    return snapshot ? { ok: true, snapshot } : { ok: false, reason: 'no-progression' };
  } catch {
    return { ok: false, reason: 'failed' };
  }
}
