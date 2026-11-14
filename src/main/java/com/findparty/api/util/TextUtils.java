package com.findparty.api.util;

import java.text.Normalizer;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

public final class TextUtils {

    private TextUtils() {
    }

    /** "São Paulo " → "sao paulo": sem acentos, minúsculo, espaços colapsados. Usado em buscas por cidade. */
    public static String normalizeCity(String city) {
        String noAccents = Normalizer.normalize(city, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    /** Trim; string vazia vira null. */
    public static @Nullable String blankToNull(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }

    public static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
