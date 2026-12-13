package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.Size;

import com.findparty.api.model.user.AttendanceVisibility;
import org.jspecify.annotations.Nullable;

/**
 * PATCH: campos nulos são ignorados. Para remover bio/foto, envie string vazia. {@code privateAccount}: true
 * fecha a conta (novos seguidores passam a depender de aprovação); false a reabre e aceita os pedidos pendentes.
 */
public record UpdateProfileRequest(
        @Nullable @Size(min = 1, max = 100) String name,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @Size(max = 500) String bio,
        @Nullable @Size(max = 300) String photoKey,
        @Nullable AttendanceVisibility attendanceVisibility,
        @Nullable Boolean privateAccount) {
}
