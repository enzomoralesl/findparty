package com.findparty.api.dto.request.media;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PresignUploadRequest(@NotNull UploadPurpose purpose,
                                   @NotBlank String contentType,
                                   @NotNull @Positive Long sizeBytes) {

    public enum UploadPurpose {
        AVATAR(5L * 1024 * 1024, "avatar"),
        PARTY_IMAGE(10L * 1024 * 1024, "party"),
        POST_IMAGE(10L * 1024 * 1024, "post"),
        VENUE_IMAGE(10L * 1024 * 1024, "venue");

        private final long maxBytes;
        private final String prefix;

        UploadPurpose(long maxBytes, String prefix) {
            this.maxBytes = maxBytes;
            this.prefix = prefix;
        }

        public long maxBytes() {
            return maxBytes;
        }

        public String prefix() {
            return prefix;
        }
    }
}
