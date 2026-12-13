package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.findparty.api.model.user.AttendanceVisibility;
import com.findparty.api.model.user.Role;
import org.jspecify.annotations.Nullable;

/** Perfil do próprio usuário (inclui e-mail, papel e preferências). */
public record UserProfileResponse(UUID id,
                                  String name,
                                  String username,
                                  String email,
                                  boolean emailVerified,
                                  String city,
                                  @Nullable String photoUrl,
                                  @Nullable String bio,
                                  @Nullable LocalDate birthDate,
                                  Role role,
                                  AttendanceVisibility attendanceVisibility,
                                  boolean privateAccount,
                                  Instant createdAt) {
}
