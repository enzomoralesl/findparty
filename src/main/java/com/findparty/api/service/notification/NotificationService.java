package com.findparty.api.service.notification;

import java.time.Clock;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.notification.NotificationResponse;
import com.findparty.api.dto.response.notification.UnreadCountResponse;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.NotificationMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.notification.NotificationRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import com.findparty.api.service.user.CurrentUserService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Notificações dentro do app: listar, contar as não lidas e marcar como lidas. */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final CurrentUserService currentUser;
    private final ContentVisibilityPolicy visibility;
    private final NotificationMapper mapper;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, CurrentUserService currentUser,
                               ContentVisibilityPolicy visibility, NotificationMapper mapper, Clock clock) {
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.visibility = visibility;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(AuthenticatedUser principal, boolean unreadOnly, Pageable pageable) {
        User me = currentUser.require(principal);
        // quem bloqueou esta pessoa é invisível para ela: o aviso chega, mas sem o autor
        Viewer viewer = visibility.viewerOf(me);
        return PageResponse.of(notifications.findForRecipient(me.getId(), unreadOnly, pageable),
                n -> mapper.toResponse(n, n.getActor() != null && viewer.isBlockedBy(n.getActor())));
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        return new UnreadCountResponse(notifications.countByRecipientIdAndReadAtIsNull(me.getId()));
    }

    /** Idempotente para uma notificação já lida; 404 se ela não existe ou é de outra pessoa. */
    @Transactional
    public void markRead(AuthenticatedUser principal, Long notificationId) {
        User me = currentUser.require(principal);
        if (notifications.markRead(notificationId, me.getId(), clock.instant()) == 0
                && !notifications.existsByIdAndRecipientId(notificationId, me.getId())) {
            throw new NotFoundException("Notificação");
        }
    }

    @Transactional
    public void markAllRead(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        notifications.markAllRead(me.getId(), clock.instant());
    }
}
