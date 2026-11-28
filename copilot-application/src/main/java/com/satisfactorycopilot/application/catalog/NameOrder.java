package com.satisfactorycopilot.application.catalog;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.Function;

/** Ordre des listes du catalogue (D-23) : par nom selon la langue du catalogue, puis par id, pour un ordre total. */
public final class NameOrder {

    private NameOrder() {
    }

    public static <T> Comparator<T> of(Locale locale, Function<T, String> name, Function<T, String> id) {
        // Collator n'est pas sûr entre threads : une instance par comparateur, donc par requête.
        Collator collator = Collator.getInstance(locale);
        return Comparator.comparing(name, collator).thenComparing(id);
    }
}
