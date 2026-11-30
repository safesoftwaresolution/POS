package com.sciencebot.pos.purchaseimports.internal.services;

import java.text.Normalizer;
import java.util.Locale;

/** Comparison key without accents, case or punctuation: "Fríjol, Cargamanto!" and "frijol cargamanto" match. */
final class TextKey {
    private static final int MAX_LENGTH = 200;

    private TextKey() {
    }

    static String of(String text) {
        if (text == null) {
            return "";
        }
        String key = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip();
        return key.length() > MAX_LENGTH ? key.substring(0, MAX_LENGTH).strip() : key;
    }
}
