package com.findparty.api.service.event;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * Eventos de domínio publicados pelos services (ApplicationEventPublisher) e consumidos após o commit:
 * o ActivityRecorder alimenta o feed e o NotificationRecorder gera as notificações. Ids internos (Long).
 */
public sealed interface DomainEvent {

    /** Ator usado quando a mudança vem do sistema (importação), sem um usuário responsável. */
    long SYSTEM = -1L;

    Long actorId();

    /** Eventos ligados a uma festa. */
    sealed interface PartyEvent extends DomainEvent {
        Long partyId();
    }

    record PartyPublished(Long actorId, Long partyId) implements PartyEvent {
    }

    record PartyLiked(Long actorId, Long partyId) implements PartyEvent {
    }

    record PartyUnliked(Long actorId, Long partyId) implements PartyEvent {
    }

    record PartyRated(Long actorId, Long partyId, Long ratingId) implements PartyEvent {
    }

    record PartyRatingRemoved(Long actorId, Long partyId, Long ratingId) implements PartyEvent {
    }

    /** O organizador respondeu à avaliação {@code ratingId}, feita por {@code ratingAuthorId}. */
    record RatingReplied(Long actorId, Long partyId, Long ratingAuthorId) implements PartyEvent {
    }

    /** O autor editou uma avaliação que já tinha resposta do organizador; a resposta ficou desatualizada. */
    record RatingEdited(Long actorId, Long partyId, Long ratingId) implements PartyEvent {
    }

    record CommentCreated(Long actorId, Long partyId, Long commentId) implements PartyEvent {
    }

    /**
     * {@code actorId} mencionou {@code mentionedUserId} num post ({@code inPost}) ou num comentário.
     * {@code targetPublicId}: o post, ou o comentário de topo da conversa.
     */
    record UserMentioned(Long actorId, Long partyId, Long mentionedUserId, boolean inPost, UUID targetPublicId)
            implements PartyEvent {
    }

    record CommentRemoved(Long actorId, Long partyId, Long commentId) implements PartyEvent {
    }

    /** Comentário ocultado por denúncias voltou ao ar; a atividade é recriada com a data original. */
    record CommentRestored(Long actorId, Long partyId, Long commentId, Instant originalAt) implements PartyEvent {
    }

    record PostCreated(Long actorId, Long partyId, Long postId) implements PartyEvent {
    }

    record PostRemoved(Long actorId, Long partyId, Long postId) implements PartyEvent {
    }

    record PostRestored(Long actorId, Long partyId, Long postId, Instant originalAt) implements PartyEvent {
    }

    record AttendingMarked(Long actorId, Long partyId) implements PartyEvent {
    }

    record AttendingRemoved(Long actorId, Long partyId) implements PartyEvent {
    }

    /** O local de uma festa publicada mudou (a data continua a mesma). */
    record PartyScheduleChanged(Long actorId, Long partyId, @Nullable String summary) implements PartyEvent {
    }

    /** A data de uma festa publicada mudou: remarcação de festa adiada ou edição da data. */
    record PartyRescheduled(Long actorId, Long partyId) implements PartyEvent {
    }

    /** O organizador foi banido: a festa fica suspensa até ele ser reativado. */
    record PartySuspended(Long actorId, Long partyId) implements PartyEvent {
    }

    /** O organizador foi reativado: a festa suspensa voltou ao ar. */
    record PartyResumed(Long actorId, Long partyId) implements PartyEvent {
    }

    record PartyPostponed(Long actorId, Long partyId) implements PartyEvent {
    }

    record PartyCancelled(Long actorId, Long partyId) implements PartyEvent {
    }

    /** Festa retirada do ar pela moderação. */
    record PartyRemoved(Long actorId, Long partyId) implements PartyEvent {
    }

    /** A reivindicação de {@code claimantId} sobre a festa importada foi decidida. */
    record PartyClaimDecided(Long actorId, Long partyId, Long claimantId, boolean approved) implements PartyEvent {
    }

    record UserFollowed(Long actorId, Long followedUserId) implements DomainEvent {
    }

    /** {@code actorId} pediu para seguir a conta privada de {@code targetUserId}. */
    record FollowRequested(Long actorId, Long targetUserId) implements DomainEvent {
    }

    /** {@code actorId} aceitou o pedido de {@code requesterId} para segui-lo. */
    record FollowRequestAccepted(Long actorId, Long requesterId) implements DomainEvent {
    }

    record OrganizerRequestDecided(Long actorId, Long userId, boolean approved) implements DomainEvent {
    }
}
