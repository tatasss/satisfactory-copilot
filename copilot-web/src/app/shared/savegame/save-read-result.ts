import type { FactorySnapshotDto } from '../../api/generated';

/** Pourquoi la lecture a échoué : fichier illisible, sans progression, ou échec de l'extraction. */
export type SaveReadFailure = 'not-a-save' | 'no-progression' | 'failed';

/** Réponse du worker de lecture (`save-reader.worker.ts`) : le relevé d'usine, ou la raison de l'échec. */
export type SaveReadResult = { ok: true; snapshot: FactorySnapshotDto } | { ok: false; reason: SaveReadFailure };
