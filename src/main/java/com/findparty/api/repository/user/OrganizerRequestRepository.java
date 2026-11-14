package com.findparty.api.repository.user;

import java.util.Optional;

import com.findparty.api.model.user.OrganizerRequest;
import com.findparty.api.model.user.OrganizerRequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, Long> {

    boolean existsByUserIdAndStatus(Long userId, OrganizerRequestStatus status);

    Optional<OrganizerRequest> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    @EntityGraph(attributePaths = "user")
    Page<OrganizerRequest> findByStatus(OrganizerRequestStatus status, Pageable pageable);
}
