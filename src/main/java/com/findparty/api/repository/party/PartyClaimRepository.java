package com.findparty.api.repository.party;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.findparty.api.model.party.PartyClaim;
import com.findparty.api.model.party.PartyClaimStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PartyClaimRepository extends JpaRepository<PartyClaim, Long> {

    boolean existsByPartyIdAndUserIdAndStatus(Long partyId, Long userId, PartyClaimStatus status);

    @EntityGraph(attributePaths = {"party", "user"})
    @Query("select c from PartyClaim c where c.status = :status order by c.createdAt asc, c.id asc")
    Page<PartyClaim> findByStatusOldestFirst(@Param("status") PartyClaimStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"party", "user"})
    @Query("select c from PartyClaim c where c.id = :id")
    Optional<PartyClaim> findDetailedById(@Param("id") Long id);

    List<PartyClaim> findByPartyIdAndStatus(Long partyId, PartyClaimStatus status);

    /** Conta excluída: as reivindicações pendentes dela saem da fila. */
    @Modifying
    @Query("""
            update PartyClaim c set c.status = :cancelled, c.decidedAt = :now
            where c.user.id = :userId and c.status = :pending
            """)
    int closePendingOf(@Param("userId") Long userId, @Param("pending") PartyClaimStatus pending,
                       @Param("cancelled") PartyClaimStatus cancelled, @Param("now") Instant now);
}
