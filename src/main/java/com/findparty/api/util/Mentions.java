package com.findparty.api.util;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrai as menções ({@code @username}) de um texto. Segue o formato do username ({@code [A-Za-z0-9._]{3,30}}):
 * o @ não pode vir colado a uma letra, número, ponto ou outro @ (assim "joao@email.com" não é menção), e os
 * pontos no fim são tratados como pontuação ("valeu, @ana." menciona "ana").
 */
public final class Mentions {

    /** Menções distintas consideradas por texto; as seguintes ficam como texto comum. */
    public static final int MAX_PER_TEXT = 10;

    private static final Pattern MENTION =
            Pattern.compile("(?<![\\p{L}\\p{N}._@])@([A-Za-z0-9._]{3,30})(?![A-Za-z0-9._])");

    private Mentions() {
    }

    /** Handles distintos, em minúsculas e na ordem em que aparecem; no máximo {@link #MAX_PER_TEXT}. */
    public static List<String> extractHandles(String text) {
        Set<String> handles = new LinkedHashSet<>();
        Matcher matcher = MENTION.matcher(text);
        while (matcher.find() && handles.size() < MAX_PER_TEXT) {
            String handle = stripTrailingDots(matcher.group(1)).toLowerCase(Locale.ROOT);
            if (handle.length() >= 3) {
                handles.add(handle);
            }
        }
        return List.copyOf(handles);
    }

    private static String stripTrailingDots(String handle) {
        int end = handle.length();
        while (end > 0 && handle.charAt(end - 1) == '.') {
            end--;
        }
        return handle.substring(0, end);
    }
}
