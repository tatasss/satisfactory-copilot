/// <reference lib="webworker" />
import { readSave } from './read-save';
import type { SaveReadResult } from './save-read-result';

/**
 * Worker de lecture de la sauvegarde (D-114, D-120) : reçoit le contenu du fichier (`ArrayBuffer` transféré), lit la
 * sauvegarde avec la bibliothèque et ne renvoie que le relevé d'usine. La page ne gèle pas pendant la lecture, et la
 * bibliothèque reste dans ce chunk, hors du bundle initial.
 */
addEventListener('message', ({ data }: MessageEvent<ArrayBuffer>) => {
  const result: SaveReadResult = readSave(data);
  postMessage(result);
});
