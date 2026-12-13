package com.findparty.api.dto.response.notification;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.notification.NotificationType;
import org.jspecify.annotations.Nullable;

/**
 * {@code actor}: quem causou a notificação, quando há alguém. {@code targetId}: comentário ou post a abrir,
 * quando houver. {@code partyId} vem nulo quando a festa não pode mais ser aberta (retirada do ar pela
 * moderação); nesse caso {@code partyTitle} e {@code partyStartsAt} são a cópia guardada no aviso.
 */
public record NotificationResponse(Long id,
                                   NotificationType type,
                                   @Nullable UserSummary actor,
                                   @Nullable UUID partyId,
                                   @Nullable String partyTitle,
                                   @Nullable Instant partyStartsAt,
                                   @Nullable UUID targetId,
                                   Instant createdAt,
                                   boolean read) {
}
