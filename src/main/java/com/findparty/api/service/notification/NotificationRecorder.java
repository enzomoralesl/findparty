package com.findparty.api.service.notification;

import java.time.Clock;
import java.util.UUID;

import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.notification.Notification;
import com.findparty.api.model.notification.NotificationType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.notification.NotificationRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Transforma eventos de domínio em notificações. Roda depois do commit, de forma assíncrona: uma falha aqui
 * nunca desfaz a ação do usuário. Regras gerais: ninguém é notificado da própria ação, e não há notificação
 * individual entre duas pessoas quando uma bloqueou a outra. Avisos em massa sobre uma festa (mudança,
 * cancelamento) chegam a todos que iam, e quem foi bloqueado pelo organizador os recebe sem o autor
 * (NotificationService).
 *
 * <p>As notificações ficam no app (GET /notifications). O envio por push pode ser acrescentado aqui, a
 * partir das mesmas notificações, sem mudar os services.
 */
@Component
public class NotificationRecorder {

    private static final Logger log = LoggerFactory.getLogger(NotificationRecorder.class);

    private final NotificationRepository notifications;
    private final UserRepository users;
    private final PartyRepository parties;
    private final CommentRepository comments;
    private final UserBlockRepository blocks;
    private final Clock clock;

    public NotificationRecorder(NotificationRepository notifications, UserRepository users, PartyRepository parties,
                                CommentRepository comments, UserBlockRepository blocks, Clock clock) {
        this.notifications = notifications;
        this.users = users;
        this.parties = parties;
        this.comments = comments;
        this.blocks = blocks;
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(DomainEvent event) {
        try {
            switch (event) {
                case DomainEvent.UserFollowed e ->
                        notify(e.followedUserId(), NotificationType.NEW_FOLLOWER, e.actorId(), null, null);
                case DomainEvent.FollowRequested e ->
                        notify(e.targetUserId(), NotificationType.FOLLOW_REQUEST, e.actorId(), null, null);
                case DomainEvent.FollowRequestAccepted e ->
                        notify(e.requesterId(), NotificationType.FOLLOW_ACCEPTED, e.actorId(), null, null);
                case DomainEvent.CommentCreated e -> onComment(e);
                case DomainEvent.UserMentioned e -> notify(e.mentionedUserId(),
                        e.inPost() ? NotificationType.POST_MENTION : NotificationType.COMMENT_MENTION,
                        e.actorId(), e.partyId(), e.targetPublicId());
                case DomainEvent.PartyRated e -> notifyOrganizer(e.partyId(), NotificationType.PARTY_RATED, e.actorId());
                case DomainEvent.RatingReplied e ->
                        notify(e.ratingAuthorId(), NotificationType.RATING_REPLY, e.actorId(), e.partyId(), null);
                case DomainEvent.RatingEdited e ->
                        notifyOrganizer(e.partyId(), NotificationType.RATING_EDITED, e.actorId());
                case DomainEvent.PartyScheduleChanged e -> notifyAudience(NotificationType.PARTY_CHANGED, e);
                case DomainEvent.PartyRescheduled e -> notifyAudience(NotificationType.PARTY_RESCHEDULED, e);
                case DomainEvent.PartyPostponed e -> notifyAudience(NotificationType.PARTY_POSTPONED, e);
                case DomainEvent.PartyCancelled e -> notifyAudience(NotificationType.PARTY_CANCELLED, e);
                case DomainEvent.PartySuspended e -> notifyAudience(NotificationType.PARTY_SUSPENDED, e);
                case DomainEvent.PartyResumed e -> notifyAudience(NotificationType.PARTY_RESUMED, e);
                case DomainEvent.PartyRemoved e -> onPartyRemoved(e);
                case DomainEvent.PartyPublished e -> parties.findById(e.partyId())
                        .filter(party -> party.getVenue() != null)
                        .ifPresent(party -> notifications.notifyVenueFollowers(
                                NotificationType.NEW_PARTY_AT_VENUE.name(), e.actorId(), e.partyId(),
                                party.getVenue().getId()));
                // a decisão é da moderação: o administrador não aparece como autor
                case DomainEvent.OrganizerRequestDecided e -> notify(e.userId(), e.approved()
                        ? NotificationType.ORGANIZER_REQUEST_APPROVED
                        : NotificationType.ORGANIZER_REQUEST_REJECTED, null, null, null);
                case DomainEvent.PartyClaimDecided e -> notify(e.claimantId(), e.approved()
                        ? NotificationType.PARTY_CLAIM_APPROVED
                        : NotificationType.PARTY_CLAIM_REJECTED, null, e.partyId(), null);
                default -> {
                    // os demais eventos só alimentam o feed
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Falha ao gerar notificação para {}: {}", event, ex.getMessage());
        }
    }

    /** Resposta → autor do comentário respondido; comentário em post → autor do post. */
    private void onComment(DomainEvent.CommentCreated e) {
        Comment comment = comments.findById(e.commentId()).orElse(null);
        if (comment == null) {
            return;
        }
        Comment parent = comment.getParent();
        if (parent != null) {
            notify(parent.getAuthor().getId(), NotificationType.COMMENT_REPLY, e.actorId(), e.partyId(),
                    parent.getPublicId());
        } else if (comment.getPost() != null) {
            notify(comment.getPost().getAuthor().getId(), NotificationType.POST_COMMENT, e.actorId(), e.partyId(),
                    comment.getPost().getPublicId());
        }
    }

    /**
     * Festa retirada do ar: quem ia ou favoritou recebe um aviso com o título e a data guardados na própria
     * notificação, sem link; o organizador recebe o aviso dele, com acesso à festa.
     */
    private void onPartyRemoved(DomainEvent.PartyRemoved e) {
        Party party = parties.findById(e.partyId()).orElse(null);
        if (party == null) {
            return;
        }
        User organizer = party.getOrganizer();
        notifications.notifyRemovedPartyAudience(party.getId(), organizer == null ? DomainEvent.SYSTEM : organizer.getId(),
                party.getTitle(), party.getStartsAt());
        if (organizer != null) {
            notify(organizer.getId(), NotificationType.PARTY_REMOVED, null, party.getId(), null);
        }
    }

    private void notifyOrganizer(Long partyId, NotificationType type, Long actorId) {
        parties.findById(partyId)
                .map(Party::getOrganizer)
                .ifPresent(organizer -> notify(organizer.getId(), type, actorId, partyId, null));
    }

    private void notify(Long recipientId, NotificationType type, @Nullable Long actorId, @Nullable Long partyId,
                        @Nullable UUID targetPublicId) {
        boolean hasActor = actorId != null && actorId != DomainEvent.SYSTEM;
        // bloqueio nos dois sentidos: quem bloqueou não recebe nada do bloqueado, e quem foi bloqueado não fica
        // sabendo de ações de quem o bloqueou (que é invisível para ele)
        if (hasActor && (recipientId.equals(actorId) || blocks.existsEitherWay(recipientId, actorId))) {
            return;
        }
        notifications.save(new Notification(users.getReferenceById(recipientId), type,
                hasActor ? users.getReferenceById(actorId) : null,
                partyId == null ? null : parties.getReferenceById(partyId),
                targetPublicId, clock.instant()));
    }

    /** Quem marcou "vou" ou favoritou a festa. */
    private void notifyAudience(NotificationType type, DomainEvent.PartyEvent e) {
        notifications.notifyPartyAudience(type.name(), e.actorId(), e.partyId());
    }
}
