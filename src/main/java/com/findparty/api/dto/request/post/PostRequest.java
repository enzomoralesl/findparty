package com.findparty.api.dto.request.post;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

public record PostRequest(@NotBlank @Size(max = 2000) String text,
                          @Nullable @Size(max = 4) List<@NotBlank String> imageKeys) {
}
