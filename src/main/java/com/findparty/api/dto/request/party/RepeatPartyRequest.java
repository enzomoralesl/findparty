package com.findparty.api.dto.request.party;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.jspecify.annotations.Nullable;

/**
 * Repete a festa nas próximas {@code occurrences} datas. As cópias nascem como rascunho, a menos que
 * {@code publish} seja true.
 */
public record RepeatPartyRequest(@NotNull Frequency frequency,
                                 @NotNull @Min(1) @Max(12) Integer occurrences,
                                 @Nullable Boolean publish) {

    public enum Frequency {
        WEEKLY, BIWEEKLY, MONTHLY
    }
}
