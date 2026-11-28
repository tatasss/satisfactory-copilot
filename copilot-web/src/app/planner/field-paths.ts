/** Chemins JSON des erreurs de champ d'un 400 que le panneau Objectif sait placer sous un champ (D-36). */
export const ITEM_FIELD = 'targets[0].itemId';
export const RATE_FIELD = 'targets[0].ratePerMinute';
export const ALTERNATES_FIELD_PREFIX = 'alternateRecipeIds';

/** Chemin de l'erreur sur le plafond envoyé en position `index` de `resourceLimits` (pas la ligne affichée). */
export const limitRateField = (index: number) => `resourceLimits[${index}].ratePerMinute`;
const LIMIT_RATE_FIELD = /^resourceLimits\[\d+\]\.ratePerMinute$/;
/** Vrai pour une erreur que la section « Mes ressources » place sous sa ligne (D-77). */
export const isLimitRateField = (field: string) => LIMIT_RATE_FIELD.test(field);
