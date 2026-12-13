package com.findparty.api.util;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MentionsTest {

    @Test
    void extractsDistinctLowercaseHandlesInOrder() {
        assertThat(Mentions.extractHandles("@Ana e @bruno.dj, olha isso @ana"))
                .containsExactly("ana", "bruno.dj");
    }

    @Test
    void trailingDotsArePunctuation() {
        assertThat(Mentions.extractHandles("valeu, @ana. Até sábado @carla_r...")).containsExactly("ana", "carla_r");
    }

    @Test
    void emailsAndDoubleAtAreNotMentions() {
        assertThat(Mentions.extractHandles("escreve para joao@festa.com ou @@ana")).isEmpty();
    }

    @Test
    void handlesOutsideTheUsernameFormatAreIgnored() {
        assertThat(Mentions.extractHandles("@ab @" + "x".repeat(31) + " @ok_")).containsExactly("ok_");
    }

    @Test
    void atMostTenPeoplePerText() {
        String text = IntStream.rangeClosed(1, 12).mapToObj(i -> "@user" + i).collect(Collectors.joining(" "));

        assertThat(Mentions.extractHandles(text)).hasSize(Mentions.MAX_PER_TEXT).startsWith("user1").endsWith("user10");
    }
}
