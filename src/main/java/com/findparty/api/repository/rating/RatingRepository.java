package com.findparty.api.repository.rating;

import java.util.Optional;

import com.findparty.api.model.rating.Rating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    Optional<Rating> findByUserIdAndPartyId(Long userId, Long partyId);

    boolean existsByUserIdAndPartyId(Long userId, Long partyId);

    @EntityGraph(attributePaths = "user")
    Page<Rating> findByPartyId(Long partyId, Pageable pageable);

    @EntityGraph(attributePaths = "party")
    Page<Rating> findByUserId(Long userId, Pageable pageable);

    long countByUserId(Long userId);
}
