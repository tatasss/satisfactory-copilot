import type { AssistantUsageDto } from '../../api/generated';
import { formatNumber } from '../../shared/format/format';

/** Ce que la ligne de coût d'un échange sait dire (D-132) ; tout est facultatif, une réponse interrompue n'a parfois rien. */
export interface CostInfo {
  /** Nom affiché du modèle (« Sonnet 5.5 »). */
  readonly modelName?: string;
  readonly toolCalls?: number;
  readonly usage?: AssistantUsageDto;
}

/**
 * Ligne de coût discrète sous une réponse : « Sonnet 5.5 · 2 outils · entrée 1 200 · cache lu 3 400 · cache écrit 0 ·
 * sortie 560 tokens ». Les éléments absents sont omis (pas d'outil appelé : pas de « 0 outil ») ; chaîne vide s'il n'y
 * a rien à dire. Pas de prix : il faudrait tenir une table de tarifs (D-132).
 */
export function formatCostLine({ modelName, toolCalls, usage }: CostInfo): string {
  const parts: string[] = [];
  if (modelName) {
    parts.push(modelName);
  }
  if (toolCalls) {
    parts.push(`${formatNumber(toolCalls)} outil${toolCalls > 1 ? 's' : ''}`);
  }
  if (usage) {
    parts.push(
      `entrée ${formatNumber(usage.input)} · cache lu ${formatNumber(usage.cacheRead)} · ` +
        `cache écrit ${formatNumber(usage.cacheWrite)} · sortie ${formatNumber(usage.output)} tokens`,
    );
  }
  return parts.join(' · ');
}
