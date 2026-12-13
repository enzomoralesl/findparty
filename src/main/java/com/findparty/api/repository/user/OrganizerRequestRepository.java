package com.findparty.api.repository.user;

import java.time.Instant;
import java.util.Optional;

import com.findparty.api.model.user.OrganizerRequest;
import com.findparty.api.model.user.OrganizerRequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, Long> {

    boolean existsByUserIdAndStatus(Long userId, OrganizerRequestStatus status);

    Optional<OrganizerRequest> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    @EntityGraph(attributePaths = "user")
    Page<OrganizerRequest> findByStatus(OrganizerRequestStatus status, Pageable pageable);

    /** Conta excluída: as solicitações pendentes dela saem da fila. */
    @Modifying
    @Query("""
            update OrganizerRequest r set r.status = :cancelled, r.decidedAt = :now
            where r.user.id = :userId and r.status = :pending
            """)
    int closePendingOf(@Param("userId") Long userId, @Param("pending") OrganizerRequestStatus pending,
                       @Param("cancelled") OrganizerRequestStatus cancelled, @Param("now") Instant now);
}
