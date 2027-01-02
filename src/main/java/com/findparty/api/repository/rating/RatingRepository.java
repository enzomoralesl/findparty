package com.findparty.api.repository.rating;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.rating.Rating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    Optional<Rating> findByUserIdAndPartyId(Long userId, Long partyId);

    @EntityGraph(attributePaths = {"user", "party", "party.organizer"})
    Optional<Rating> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = {"user", "party"})
    List<Rating> findByPublicIdIn(Collection<UUID> publicIds);

    boolean existsByUserIdAndPartyId(Long userId, Long partyId);

    /**
     * Avaliações da festa. As de contas banidas só aparecem com {@code seesBanned} (ADMIN); as de quem bloqueou
     * quem está vendo não aparecem ({@code blockFilterId}, -1 = sem filtro).
     */
    @EntityGraph(attributePaths = "user")
    @Query("""
            select r from Rating r
            where r.party.id = :partyId and (:seesBanned = true or r.user.enabled = true)
              and not exists (select 1 from UserBlock b where b.blocker = r.user and b.blocked.id = :blockFilterId)
            """)
    Page<Rating> findVisibleByPartyId(@Param("partyId") Long partyId, @Param("seesBanned") boolean seesBanned,
                                      @Param("blockFilterId") long blockFilterId, Pageable pageable);

    /** Festas que o usuário avaliou (para recalcular as médias quando ele é banido, reativado ou excluído). */
    @Query("select distinct r.party.id from Rating r where r.user.id = :userId")
    List<Long> findPartyIdsByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Rating r where r.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);

    /** Avaliações feitas pelo usuário, sem as de festas retiradas do ar pela moderação. */
    @EntityGraph(attributePaths = "party")
    @Query("select r from Rating r where r.user.id = :userId and r.party.status <> REMOVIDA")
    Page<Rating> findVisibleByUserId(@Param("userId") Long userId, Pageable pageable);

    long countByUserId(Long userId);
}
