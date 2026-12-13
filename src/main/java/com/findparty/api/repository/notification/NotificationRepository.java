package com.findparty.api.repository.notification;

import java.time.Instant;

import com.findparty.api.model.notification.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Nas inserções em lote, {@code actorId} = -1 significa "sem ator" (mudança feita pelo sistema); o próprio
 * ator nunca recebe a notificação da sua ação.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @EntityGraph(attributePaths = {"actor", "party"})
    @Query("""
            select n from Notification n
            where n.recipient.id = :recipientId and (:unreadOnly = false or n.readAt is null)
            order by n.createdAt desc, n.id desc
            """)
    Page<Notification> findForRecipient(@Param("recipientId") Long recipientId,
                                        @Param("unreadOnly") boolean unreadOnly,
                                        Pageable pageable);

    long countByRecipientIdAndReadAtIsNull(Long recipientId);

    boolean existsByIdAndRecipientId(Long id, Long recipientId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.id = :id and n.recipient.id = :recipientId and n.readAt is null")
    int markRead(@Param("id") Long id, @Param("recipientId") Long recipientId, @Param("now") Instant now);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.recipient.id = :recipientId and n.readAt is null")
    int markAllRead(@Param("recipientId") Long recipientId, @Param("now") Instant now);

    @Modifying
    @Query("delete from Notification n where n.recipient.id = :userId")
    int deleteAllForRecipient(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Notification n where n.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);

    /** Avisa quem marcou "vou" ou favoritou a festa. */
    @Modifying
    @Query(value = """
            insert into notifications (recipient_id, type, actor_id, party_id, created_at)
            select distinct x.user_id, cast(:type as varchar), nullif(:actorId, -1), :partyId, now()
            from (select user_id from attendances where party_id = :partyId and status = 'GOING'
                  union
                  select user_id from favorites where party_id = :partyId) x
            join users u on u.id = x.user_id and u.deleted_at is null
            where x.user_id <> :actorId
            """, nativeQuery = true)
    int notifyPartyAudience(@Param("type") String type, @Param("actorId") long actorId, @Param("partyId") Long partyId);

    /** Avisa quem segue o local de que uma festa foi anunciada nele. */
    @Modifying
    @Query(value = """
            insert into notifications (recipient_id, type, actor_id, party_id, created_at)
            select f.user_id, cast(:type as varchar), nullif(:actorId, -1), :partyId, now()
            from venue_follows f
            join users u on u.id = f.user_id and u.deleted_at is null
            where f.venue_id = :venueId and f.user_id <> :actorId
            """, nativeQuery = true)
    int notifyVenueFollowers(@Param("type") String type, @Param("actorId") long actorId,
                             @Param("partyId") Long partyId, @Param("venueId") Long venueId);

    /**
     * Festa retirada do ar pela moderação: avisa quem marcou "vou" ou favoritou, menos o organizador (que
     * recebe um aviso próprio). A notificação guarda o título e a data e não aponta para a festa, que deixou
     * de poder ser aberta.
     */
    @Modifying
    @Query(value = """
            insert into notifications (recipient_id, type, snapshot_title, snapshot_starts_at, created_at)
            select distinct x.user_id, 'PARTY_REMOVED', cast(:title as varchar), cast(:startsAt as timestamptz), now()
            from (select user_id from attendances where party_id = :partyId and status = 'GOING'
                  union
                  select user_id from favorites where party_id = :partyId) x
            join users u on u.id = x.user_id and u.deleted_at is null
            where x.user_id <> :organizerId
            """, nativeQuery = true)
    int notifyRemovedPartyAudience(@Param("partyId") Long partyId, @Param("organizerId") long organizerId,
                                   @Param("title") String title, @Param("startsAt") Instant startsAt);

    /**
     * Lembrete para quem marcou "vou" em festas que começam até {@code until}. A chave de idempotência é
     * (usuário, festa, data de início): {@code reminded_for} guarda a data para a qual o lembrete saiu, então
     * cada pessoa recebe um lembrete por data, e uma festa remarcada gera um lembrete novo. Não há fila de
     * lembretes: só festas PUBLICADA entram, então cancelar, remover ou suspender a festa já os descarta.
     */
    @Modifying
    @Query(value = """
            with due as (
                update attendances a set reminded_for = p.starts_at
                from parties p
                where p.id = a.party_id and a.status = 'GOING'
                  and a.reminded_for is distinct from p.starts_at
                  and p.status = 'PUBLICADA' and p.starts_at > :now and p.starts_at <= :until
                returning a.user_id, a.party_id
            )
            insert into notifications (recipient_id, type, party_id, created_at)
            select due.user_id, 'PARTY_REMINDER', due.party_id, :now from due
            """, nativeQuery = true)
    int remindUpcoming(@Param("now") Instant now, @Param("until") Instant until);
}
