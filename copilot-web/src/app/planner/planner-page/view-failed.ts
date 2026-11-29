import { DestroyRef, Directive, inject } from '@angular/core';

import { PlannerState } from '../planner-state';

/**
 * Posé sur le bandeau « la vue du plan n'a pas pu se charger » (D-103) : tant qu'il existe, `PlannerState.viewFailed`
 * est vrai, pour que la région d'annonce (D-68) se taise au lieu de dire « Plan calculé ».
 */
@Directive({ selector: '[appViewFailed]' })
export class ViewFailedMark {
  constructor() {
    const state = inject(PlannerState);
    state.viewFailed.set(true);
    inject(DestroyRef).onDestroy(() => state.viewFailed.set(false));
  }
}
