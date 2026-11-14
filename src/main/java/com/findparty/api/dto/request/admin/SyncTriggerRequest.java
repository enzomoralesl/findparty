package com.findparty.api.dto.request.admin;

import java.util.List;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** Sem provider = todos os habilitados; sem cities = todas as configuradas em app.sync.cities. */
public record SyncTriggerRequest(@Nullable String provider,
                                 @Nullable @Size(max = 20) List<String> cities) {
}
