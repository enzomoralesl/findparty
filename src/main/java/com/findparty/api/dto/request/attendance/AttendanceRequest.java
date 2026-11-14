package com.findparty.api.dto.request.attendance;

import jakarta.validation.constraints.NotNull;

import com.findparty.api.model.interaction.AttendanceStatus;

/** GOING = "vou" (antes do término); ATTENDED = "fui" (até 30 dias após o término). */
public record AttendanceRequest(@NotNull AttendanceStatus status) {
}
