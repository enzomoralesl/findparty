package com.findparty.api.mapper;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.notification.NotificationResponse;
import com.findparty.api.model.notification.Notification;
import com.findparty.api.model.notification.NotificationType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {

    private final UserMapper userMapper;

    public NotificationMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /**
     * Título e data vêm da cópia guardada no aviso, quando há (festa retirada do ar). O link para a festa só
     * vem quando ela pode ser aberta por quem recebe: festa visível ao público, ou o aviso de remoção
     * enviado ao próprio organizador. Um ator que foi banido ou excluído depois não é mostrado.
     */
    public NotificationResponse toResponse(Notification n) {
        return toResponse(n, false);
    }

    /** {@code hideActor}: o autor bloqueou quem recebe e é invisível para ele (ContentVisibilityPolicy). */
    public NotificationResponse toResponse(Notification n, boolean hideActor) {
        Party party = n.getParty();
        User actor = n.getActor();
        boolean openable = party != null
                && (party.getStatus().isPublic() || n.getType() == NotificationType.PARTY_REMOVED);
        UUID partyId = openable ? party.getPublicId() : null;
        String title = n.getSnapshotTitle() != null ? n.getSnapshotTitle() : party == null ? null : party.getTitle();
        Instant startsAt = n.getSnapshotStartsAt() != null ? n.getSnapshotStartsAt()
                : party == null ? null : party.getStartsAt();
        return new NotificationResponse(n.getId(), n.getType(),
                actor == null || !actor.isActive() || hideActor ? null : userMapper.toSummary(actor),
                partyId, title, startsAt, n.getTargetPublicId(), n.getCreatedAt(), n.getReadAt() != null);
    }
}
