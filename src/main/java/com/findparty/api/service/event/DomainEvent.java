package com.findparty.api.service.event;

import org.jspecify.annotations.Nullable;

/**
 * Eventos de domínio publicados pelos services (ApplicationEventPublisher) e consumidos após o commit
 * (ex.: ActivityRecorder alimenta o feed). Ids internos (Long).
 */
public sealed interface DomainEvent {

    Long actorId();

    Long partyId();

    record PartyPublished(Long actorId, Long partyId) implements DomainEvent {
    }

    record PartyLiked(Long actorId, Long partyId) implements DomainEvent {
    }

    record PartyUnliked(Long actorId, Long partyId) implements DomainEvent {
    }

    record PartyRated(Long actorId, Long partyId, Long ratingId) implements DomainEvent {
    }

    record PartyRatingRemoved(Long actorId, Long partyId, Long ratingId) implements DomainEvent {
    }

    record CommentCreated(Long actorId, Long partyId, Long commentId) implements DomainEvent {
    }

    record CommentRemoved(Long actorId, Long partyId, Long commentId) implements DomainEvent {
    }

    record PostCreated(Long actorId, Long partyId, Long postId) implements DomainEvent {
    }

    record PostRemoved(Long actorId, Long partyId, Long postId) implements DomainEvent {
    }

    record AttendingMarked(Long actorId, Long partyId) implements DomainEvent {
    }

    record AttendingRemoved(Long actorId, Long partyId) implements DomainEvent {
    }

    /** Data/local de uma festa publicada mudou: gancho para notificar quem marcou "vou". */
    record PartyScheduleChanged(Long actorId, Long partyId, @Nullable String summary) implements DomainEvent {
    }
}
