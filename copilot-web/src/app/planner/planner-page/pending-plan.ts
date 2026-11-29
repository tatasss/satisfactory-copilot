import type { PlanMode } from '../planner-state';

/** Clé de `sessionStorage` où « Réessayer » met le formulaire à l'abri du rechargement de la page (D-103). */
const KEY = 'copilot.pending-plan';

/** Le mode et le formulaire du panneau Objectif, tels qu'ils étaient avant le rechargement. */
export interface PendingPlan {
  mode: PlanMode;
  /** Instantané du formulaire ; le panneau Objectif en vérifie la forme, il vient d'un stockage que rien ne garantit. */
  form: unknown;
}

/** Écrit l'instantané ; sans stockage ou stockage refusé, ne fait rien : la page se recharge alors comme avant. */
export function savePendingPlan(win: Window | null, pending: PendingPlan): void {
  try {
    win?.sessionStorage.setItem(KEY, JSON.stringify(pending));
  } catch {
    // Stockage absent, plein ou refusé : le rechargement se fait quand même, sans garder le formulaire.
  }
}

/**
 * Lit l'instantané laissé avant un rechargement, et l'efface : il ne sert qu'une fois. `undefined` s'il n'y en a pas ou
 * si le stockage est inaccessible ; `'invalid'` si son contenu n'a pas la forme attendue, le plus souvent celui d'un
 * client d'avant un déploiement (D-108).
 */
export function takePendingPlan(win: Window | null): PendingPlan | 'invalid' | undefined {
  let raw: string | null | undefined;
  try {
    raw = win?.sessionStorage.getItem(KEY);
    if (raw != null) {
      win?.sessionStorage.removeItem(KEY);
    }
  } catch {
    // Lecture refusée, ou clé impossible à effacer : la restaurer la rejouerait à chaque démarrage de l'onglet.
    return undefined;
  }
  if (!raw) {
    return undefined;
  }
  try {
    const parsed: unknown = JSON.parse(raw);
    if (typeof parsed !== 'object' || parsed === null || !('mode' in parsed) || !('form' in parsed)) {
      return 'invalid';
    }
    const { mode, form } = parsed;
    return mode === 'FIXED' || mode === 'MAXIMISE' ? { mode, form } : 'invalid';
  } catch {
    return 'invalid';
  }
}
