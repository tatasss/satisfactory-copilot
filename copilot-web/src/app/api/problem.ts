import { HttpErrorResponse } from '@angular/common/http';

import type { FieldErrorDto, InfeasibleProblem, InvalidRequestProblem } from './generated';

/** Texte fixe d'un serveur injoignable ou en erreur interne : un 500 ne porte aucun détail (D-22). */
export const UNAVAILABLE_DETAIL = 'Le serveur ne répond pas.';

const REFUSED_DETAIL = 'Requête refusée par le serveur.';

/**
 * Erreur d'API lue depuis un ProblemDetail (D-22, D-36). Le `detail` est déjà en français. `refused` couvre
 * `unknown-reference` et les autres refus 4xx du serveur (404, 405, 415…) : réessayer n'y changerait rien.
 */
export type Problem =
  | { kind: 'invalid-request'; detail: string; fieldErrors: FieldErrorDto[] }
  | { kind: 'refused'; detail: string }
  | { kind: 'infeasible'; detail: string; infeasible: InfeasibleProblem }
  | { kind: 'unavailable'; detail: string };

/** Transforme une erreur HTTP (ou toute autre erreur) en {@link Problem}. */
export function toProblem(error: unknown): Problem {
  if (!(error instanceof HttpErrorResponse) || !isProblemBody(error.error)) {
    return unavailable();
  }
  const body = error.error;
  switch (body.type) {
    case '/problems/invalid-request':
      return {
        kind: 'invalid-request',
        detail: body.detail ?? REFUSED_DETAIL,
        fieldErrors: (body as InvalidRequestProblem).errors ?? [],
      };
    case '/problems/infeasible-plan':
      return { kind: 'infeasible', detail: body.detail ?? REFUSED_DETAIL, infeasible: body as InfeasibleProblem };
    default:
      return error.status >= 400 && error.status < 500
        ? { kind: 'refused', detail: body.detail ?? REFUSED_DETAIL }
        : unavailable();
  }
}

function unavailable(): Problem {
  return { kind: 'unavailable', detail: UNAVAILABLE_DETAIL };
}

function isProblemBody(body: unknown): body is { type: string; detail?: string } {
  return typeof body === 'object' && body !== null && typeof (body as { type?: unknown }).type === 'string';
}
