package com.culturaalsur.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/** URL slugs: "¿Qué es la Filosofía?" → "que-es-la-filosofia". */
public final class Slugs {

    public static final int MAX_LENGTH = 80;

    private Slugs() {}

    public static String slugify(String text) {
        if (text == null) return "";
        String ascii = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")          // strip accents
                .replace('ñ', 'n').replace('Ñ', 'n')
                .toLowerCase(Locale.ROOT);
        String slug = ascii.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (slug.length() > MAX_LENGTH) {
            slug = slug.substring(0, MAX_LENGTH);
            int cut = slug.lastIndexOf('-');
            if (cut > MAX_LENGTH / 2) slug = slug.substring(0, cut);
        }
        return slug;
    }

    /**
     * The slug for {@code text}, made unique with a "-2", "-3"… suffix while
     * {@code taken} says it is already used. Falls back to "post" when the text
     * has no letters or digits.
     */
    public static String unique(String text, Predicate<String> taken) {
        String base = slugify(text);
        if (base.isEmpty()) base = "post";
        String candidate = base;
        for (int n = 2; taken.test(candidate); n++) {
            candidate = base + "-" + n;
        }
        return candidate;
    }
}
