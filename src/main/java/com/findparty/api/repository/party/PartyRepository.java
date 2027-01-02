package com.findparty.api.repository.party;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartyRepository extends JpaRepository<Party, Long>, PartySearchRepository {

    @EntityGraph(attributePaths = {"organizer", "genres", "venue"})
    Optional<Party> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = "organizer")
    List<Party> findByPublicIdIn(Collection<UUID> publicIds);

    Optional<Party> findByProviderAndExternalId(String provider, String externalId);

    Page<Party> findByOrganizerId(Long organizerId, Pageable pageable);

    /** Fusos em uso nas festas publicadas: "hoje" e "fim de semana" são calculados no fuso de cada festa. */
    @Query("select distinct p.timezone from Party p where p.status = PUBLICADA")
    List<String> findPublishedTimezones();

    @Query("select p from Party p where p.seriesId = :seriesId and p.status in :statuses order by p.startsAt asc")
    List<Party> findBySeries(@Param("seriesId") UUID seriesId, @Param("statuses") Collection<PartyStatus> statuses);

    // ---- listagens públicas por organizador e por local ----

    @Query("""
            select p from Party p
            where p.organizer.id = :organizerId
              and (p.status = ADIADA or (p.status = PUBLICADA and p.endsAt >= :now))
            order by p.startsAt asc
            """)
    Page<Party> findUpcomingByOrganizer(@Param("organizerId") Long organizerId, @Param("now") Instant now, Pageable pageable);

    @Query("""
            select p from Party p
            where p.organizer.id = :organizerId
              and (p.status in (ENCERRADA, CANCELADA) or (p.status = PUBLICADA and p.endsAt < :now))
            order by p.startsAt desc
            """)
    Page<Party> findPastByOrganizer(@Param("organizerId") Long organizerId, @Param("now") Instant now, Pageable pageable);

    @Query("""
            select p from Party p
            where p.venue.id = :venueId
              and (p.status = ADIADA or (p.status = PUBLICADA and p.endsAt >= :now))
            order by p.startsAt asc
            """)
    Page<Party> findUpcomingByVenue(@Param("venueId") Long venueId, @Param("now") Instant now, Pageable pageable);

    @Query("""
            select p from Party p
            where p.venue.id = :venueId
              and (p.status in (ENCERRADA, CANCELADA) or (p.status = PUBLICADA and p.endsAt < :now))
            order by p.startsAt desc
            """)
    Page<Party> findPastByVenue(@Param("venueId") Long venueId, @Param("now") Instant now, Pageable pageable);

    // ---- festas de um organizador que sai da plataforma ----

    @Query("""
            select p from Party p
            where p.organizer.id = :organizerId
              and (p.status = ADIADA or (p.status = PUBLICADA and p.endsAt >= :now))
            """)
    List<Party> findUpcomingOwnedBy(@Param("organizerId") Long organizerId, @Param("now") Instant now);

    /** Como {@link #findUpcomingOwnedBy}, mais as suspensas: tudo o que é cancelado quando a conta é excluída. */
    @Query("""
            select p from Party p
            where p.organizer.id = :organizerId
              and (p.status in (ADIADA, SUSPENSA) or (p.status = PUBLICADA and p.endsAt >= :now))
            """)
    List<Party> findOpenOwnedBy(@Param("organizerId") Long organizerId, @Param("now") Instant now);

    @Query("select p from Party p where p.organizer.id = :organizerId and p.status = SUSPENSA")
    List<Party> findSuspendedOwnedBy(@Param("organizerId") Long organizerId);

    /**
     * Recalcula soma e contagem de avaliações das festas informadas, contando só as avaliações de contas
     * ativas. Usado quando uma conta é banida, reativada ou excluída.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            update parties p
            set rating_sum = s.total, rating_count = s.cnt
            from (select pp.id as party_id,
                         coalesce(sum(r.score) filter (where u.enabled and u.deleted_at is null), 0) as total,
                         count(r.id) filter (where u.enabled and u.deleted_at is null) as cnt
                  from parties pp
                  left join ratings r on r.party_id = pp.id
                  left join users u on u.id = r.user_id
                  where pp.id in (:partyIds)
                  group by pp.id) s
            where p.id = s.party_id
            """, nativeQuery = true)
    int recomputeRatings(@Param("partyIds") Collection<Long> partyIds);

    @Modifying
    @Query("delete from Party p where p.organizer.id = :organizerId and p.status = RASCUNHO")
    int deleteDraftsOf(@Param("organizerId") Long organizerId);

    // ---- contadores atômicos (nunca read-modify-write) ----

    @Modifying
    @Query(value = "update parties set like_count = greatest(like_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementLikes(@Param("id") Long id, @Param("delta") int delta);

    @Modifying
    @Query(value = "update parties set favorite_count = greatest(favorite_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementFavorites(@Param("id") Long id, @Param("delta") int delta);

    @Modifying
    @Query(value = "update parties set going_count = greatest(going_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementGoing(@Param("id") Long id, @Param("delta") int delta);

    @Modifying
    @Query(value = """
            update parties set rating_sum = rating_sum + :sumDelta, rating_count = rating_count + :countDelta
            where id = :id
            """, nativeQuery = true)
    void adjustRatings(@Param("id") Long id, @Param("sumDelta") int sumDelta, @Param("countDelta") int countDelta);

    @Query(value = "select like_count from parties where id = :id", nativeQuery = true)
    int currentLikeCount(@Param("id") Long id);

    @Query(value = "select favorite_count from parties where id = :id", nativeQuery = true)
    int currentFavoriteCount(@Param("id") Long id);

    // ---- jobs ----

    @Modifying
    @Query("update Party p set p.status = :ended where p.status = :published and p.endsAt < :now")
    int markEnded(@Param("now") Instant now,
                  @Param("published") PartyStatus published,
                  @Param("ended") PartyStatus ended);

    @Modifying
    @Query(value = "update parties set trending_score = 0 where trending_score <> 0", nativeQuery = true)
    int resetTrending();

    /**
     * Score de "em alta": likes (1), "vou" (1.5) e favoritos (2) dos últimos 7 dias, com meia-vida de 48h.
     */
    @Modifying
    @Query(value = """
            with s as (
                select party_id, sum(w * power(0.5, extract(epoch from (now() - at)) / 3600.0 / 48.0)) as score
                from (
                    select party_id, created_at as at, 1.0 as w from party_likes where created_at > now() - interval '7 days'
                    union all
                    select party_id, created_at, 2.0 from favorites where created_at > now() - interval '7 days'
                    union all
                    select party_id, going_at, 1.5 from attendances
                        where status = 'GOING' and going_at > now() - interval '7 days'
                ) x
                group by party_id
            )
            update parties p set trending_score = s.score
            from s
            where p.id = s.party_id and p.status = 'PUBLICADA' and p.ends_at > now()
            """, nativeQuery = true)
    int recomputeTrending();

    /**
     * Festas importadas e futuras, dentro do raio da cidade, que não vieram nesta execução completa do sync.
     * Depois de {@code app.sync.stale-after-missed-runs} faltas seguidas a festa é exibida como "não confirmada".
     */
    @Modifying
    @Query(value = """
            update parties set missed_syncs = missed_syncs + 1
            where provider = :provider and origin = 'IMPORTADA' and starts_at > now()
              and (last_synced_at is null or last_synced_at < :runStartedAt)
              and ST_DWithin(cast(location as geography), cast(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) as geography), :radiusM)
            """, nativeQuery = true)
    int incrementMissedSyncs(@Param("provider") String provider,
                             @Param("runStartedAt") Instant runStartedAt,
                             @Param("lat") double lat,
                             @Param("lng") double lng,
                             @Param("radiusM") double radiusM);
}
