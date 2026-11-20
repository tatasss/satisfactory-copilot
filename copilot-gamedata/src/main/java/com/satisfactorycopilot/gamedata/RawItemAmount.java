package com.satisfactorycopilot.gamedata;

/**
 * Quantité telle qu'écrite dans le fichier du jeu, avant normalisation
 * (les fluides y sont exprimés en litres : 3000 = 3 m³).
 */
record RawItemAmount(String className, long amount) {
}
