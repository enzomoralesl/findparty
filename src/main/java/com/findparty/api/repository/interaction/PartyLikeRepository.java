package com.findparty.api.repository.interaction;

import com.findparty.api.model.interaction.PartyLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartyLikeRepository extends JpaRepository<PartyLike, Long> {

    /** Retorna 1 se criou, 0 se já existia (idempotente). */
    @Modifying
    @Query(value = """
            insert into party_likes (user_id, party_id) values (:userId, :partyId)
            on conflict (user_id, party_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("userId") Long userId, @Param("partyId") Long partyId);

    @Modifying
    @Query("delete from PartyLike l where l.user.id = :userId and l.party.id = :partyId")
    int deleteByPair(@Param("userId") Long userId, @Param("partyId") Long partyId);

    boolean existsByUserIdAndPartyId(Long userId, Long partyId);
}
