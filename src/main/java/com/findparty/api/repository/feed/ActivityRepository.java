package com.findparty.api.repository.feed;

import java.time.Instant;
import java.util.List;

import com.findparty.api.model.feed.Activity;
import com.findparty.api.model.feed.ActivityType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    /**
     * Feed fan-out-on-read com paginação keyset por (createdAt, id). Ignora festas em rascunho ou retiradas
     * do ar pela moderação e atores excluídos ou banidos. O "vou" (ATTENDING) de quem escolheu não aparecer
     * em lista de presença ({@code attendanceVisibility = NOBODY}) também fica de fora; o filtro é na leitura,
     * então mudar a preferência vale para as atividades antigas.
     */
    @Query("""
            select a from Activity a
            join fetch a.actor u
            join fetch a.party p
            where u.id in (select f.followee.id from Follow f where f.follower.id = :viewerId)
              and u.deletedAt is null and u.enabled = true
              and p.status not in (RASCUNHO, REMOVIDA)
              and not (a.type = ATTENDING and u.attendanceVisibility = NOBODY)
              and (a.createdAt < :cursorAt or (a.createdAt = :cursorAt and a.id < :cursorId))
            order by a.createdAt desc, a.id desc
            """)
    List<Activity> findFeedPage(@Param("viewerId") Long viewerId,
                                @Param("cursorAt") Instant cursorAt,
                                @Param("cursorId") Long cursorId,
                                Limit limit);

    @Modifying
    @Query("delete from Activity a where a.actor.id = :actorId and a.party.id = :partyId and a.type = :type")
    int deleteByActorPartyAndType(@Param("actorId") Long actorId,
                                  @Param("partyId") Long partyId,
                                  @Param("type") ActivityType type);

    @Modifying
    @Query("delete from Activity a where a.type = :type and a.refId = :refId")
    int deleteByTypeAndRef(@Param("type") ActivityType type, @Param("refId") Long refId);

    @Modifying
    @Query("delete from Activity a where a.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
