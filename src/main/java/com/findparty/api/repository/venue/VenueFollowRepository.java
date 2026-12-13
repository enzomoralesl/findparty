package com.findparty.api.repository.venue;

import com.findparty.api.model.venue.Venue;
import com.findparty.api.model.venue.VenueFollow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VenueFollowRepository extends JpaRepository<VenueFollow, Long> {

    /** Idempotente. Retorna 1 se criou. */
    @Modifying
    @Query(value = """
            insert into venue_follows (user_id, venue_id) values (:userId, :venueId)
            on conflict (user_id, venue_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("userId") Long userId, @Param("venueId") Long venueId);

    @Modifying
    @Query("delete from VenueFollow f where f.user.id = :userId and f.venue.id = :venueId")
    int deleteByPair(@Param("userId") Long userId, @Param("venueId") Long venueId);

    boolean existsByUserIdAndVenueId(Long userId, Long venueId);

    @Query(value = "select f.venue from VenueFollow f where f.user.id = :userId order by f.createdAt desc",
            countQuery = "select count(f) from VenueFollow f where f.user.id = :userId")
    Page<Venue> findFollowedBy(@Param("userId") Long userId, Pageable pageable);
}
