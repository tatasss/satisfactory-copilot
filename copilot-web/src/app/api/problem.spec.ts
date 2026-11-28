import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';

import { UNBOUNDED } from '../testing/samples';
import { UNAVAILABLE_DETAIL, toProblem } from './problem';

const problemJson = new HttpHeaders({ 'Content-Type': 'application/problem+json' });

const httpError = (status: number, error: unknown) =>
  new HttpErrorResponse({ status, error, headers: problemJson, url: '/api/plans' });

describe('lecture des ProblemDetail', () => {
  it('reconnaît un 400 invalid-request avec ses erreurs de champ', () => {
    const problem = toProblem(
      httpError(400, {
        type: '/problems/invalid-request',
        status: 400,
        detail: 'Requête invalide.',
        errors: [{ field: 'targets[0].ratePerMinute', message: 'doit être positif' }],
      }),
    );

    expect(problem).toEqual({
      kind: 'invalid-request',
      detail: 'Requête invalide.',
      fieldErrors: [{ field: 'targets[0].ratePerMinute', message: 'doit être positif' }],
    });
  });

  it('reconnaît un 400 unknown-reference comme une requête refusée', () => {
    const problem = toProblem(
      httpError(400, { type: '/problems/unknown-reference', status: 400, detail: 'Item inconnu : X.' }),
    );

    expect(problem).toEqual({ kind: 'refused', detail: 'Item inconnu : X.' });
  });

  it('montre le detail des autres refus du serveur (404, 405, 415) sans proposer de réessayer', () => {
    expect(toProblem(httpError(405, { type: '/problems/method-not-allowed', status: 405, detail: 'Méthode non permise.' }))).toEqual({
      kind: 'refused',
      detail: 'Méthode non permise.',
    });
  });

  it('reconnaît un 422 infeasible-plan et garde ses extensions', () => {
    const body = {
      type: '/problems/infeasible-plan',
      status: 422,
      detail: 'Objectif atteignable à 63 %.',
      reason: 'LP_INFEASIBLE',
      scale: 0.63,
      bottlenecks: [],
      unreachableTargets: [],
      missingSources: [],
      partialPlan: null,
    };

    expect(toProblem(httpError(422, body))).toEqual({
      kind: 'infeasible',
      detail: 'Objectif atteignable à 63 %.',
      infeasible: body,
    });
  });

  it('reconnaît un 422 unbounded-plan avec ses objectifs illimités', () => {
    expect(toProblem(httpError(422, UNBOUNDED))).toEqual({
      kind: 'unbounded',
      detail: UNBOUNDED.detail,
      unboundedTargets: UNBOUNDED.unboundedTargets,
    });
  });

  it('traite un 500 comme un serveur indisponible, sans détail interne', () => {
    expect(toProblem(httpError(500, { type: '/problems/internal-error', status: 500 }))).toEqual({
      kind: 'unavailable',
      detail: UNAVAILABLE_DETAIL,
    });
  });

  it('traite une erreur réseau (statut 0) comme un serveur indisponible', () => {
    expect(toProblem(httpError(0, new ProgressEvent('error')))).toEqual({
      kind: 'unavailable',
      detail: UNAVAILABLE_DETAIL,
    });
  });

  it('traite un corps illisible comme un serveur indisponible', () => {
    expect(toProblem(httpError(400, '<html>proxy</html>')).kind).toBe('unavailable');
    expect(toProblem(new Error('autre chose')).kind).toBe('unavailable');
  });

  it('garde un message générique quand un 400 n’a pas de detail', () => {
    expect(toProblem(httpError(400, { type: '/problems/unknown-reference' }))).toEqual({
      kind: 'refused',
      detail: 'Requête refusée par le serveur.',
    });
  });
});
