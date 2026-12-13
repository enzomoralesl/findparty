package com.findparty.api.util;

import java.text.Normalizer;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

public final class TextUtils {

    private TextUtils() {
    }

    /** "São  Paulo " → "sao paulo": sem acentos, minúsculo, espaços colapsados. Base das buscas por texto. */
    public static String normalize(String text) {
        String noAccents = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    public static String normalizeCity(String city) {
        return normalize(city);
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

    /** Escapa os curingas do LIKE (a barra invertida é o caractere de escape padrão do PostgreSQL). */
    public static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
