package com.findparty.api.repository.interaction;

import java.time.Instant;

import com.findparty.api.model.interaction.Favorite;
import com.findparty.api.model.party.Party;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FavoriteRepository extends JpaRepository<Favorite, Long> {

    @Modifying
    @Query(value = """
            insert into favorites (user_id, party_id) values (:userId, :partyId)
            on conflict (user_id, party_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("userId") Long userId, @Param("partyId") Long partyId);

    @Modifying
    @Query("delete from Favorite f where f.user.id = :userId and f.party.id = :partyId")
    int deleteByPair(@Param("userId") Long userId, @Param("partyId") Long partyId);

    boolean existsByUserIdAndPartyId(Long userId, Long partyId);

    long countByUserId(Long userId);

    @Query(value = "select f.party from Favorite f where f.user.id = :userId and f.party.endsAt >= :now order by f.party.startsAt asc",
            countQuery = "select count(f) from Favorite f where f.user.id = :userId and f.party.endsAt >= :now")
    Page<Party> findUpcoming(@Param("userId") Long userId, @Param("now") Instant now, Pageable pageable);

    @Query(value = "select f.party from Favorite f where f.user.id = :userId and f.party.endsAt < :now order by f.party.startsAt desc",
            countQuery = "select count(f) from Favorite f where f.user.id = :userId and f.party.endsAt < :now")
    Page<Party> findPast(@Param("userId") Long userId, @Param("now") Instant now, Pageable pageable);

    @Query(value = "select f.party from Favorite f where f.user.id = :userId order by f.createdAt desc",
            countQuery = "select count(f) from Favorite f where f.user.id = :userId")
    Page<Party> findAllForUser(@Param("userId") Long userId, Pageable pageable);
}
