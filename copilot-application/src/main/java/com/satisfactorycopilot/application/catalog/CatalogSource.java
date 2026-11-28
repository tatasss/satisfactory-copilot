package com.satisfactorycopilot.application.catalog;

import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;

import java.util.Locale;
import java.util.Map;

/**
 * Port de lecture des données du jeu (D-24). Les services ne reçoivent jamais le {@link GameCatalog} en dur :
 * une v2 où le front envoie les fichiers Docs n'aura qu'à fournir une autre implémentation.
 */
public interface CatalogSource {

    GameCatalog catalog();

    /** Maxima de la carte par source libre (D-08b), passés tels quels au solveur. */
    Map<ItemId, Rate> mapMaxima();

    /** Langue des noms du catalogue, qui fixe aussi l'ordre alphabétique des listes (D-23, D-27). */
    Locale locale();
}
