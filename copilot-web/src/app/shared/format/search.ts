/** Clé de recherche : sans accents ni casse, pour filtrer les noms français (« petrole » trouve « Pétrole brut »). */
export function searchKey(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}

/** Garde les éléments dont le nom contient la requête, sans tenir compte des accents ni de la casse. */
export function filterByName<T extends { name: string }>(elements: readonly T[], query: string): T[] {
  const key = searchKey(query);
  return key ? elements.filter(element => searchKey(element.name).includes(key)) : [...elements];
}
