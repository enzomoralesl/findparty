package com.findparty.api.repository.report;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.findparty.api.model.report.Report;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.model.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetPublicId(Long reporterId, ReportTargetType targetType,
                                                             UUID targetPublicId);

    /**
     * Denúncias abertas que contam para a ocultação automática: só as de contas ativas criadas até
     * {@code reporterCreatedUntil}. Contas recém-criadas não derrubam conteúdo em grupo.
     */
    @Query("""
            select count(r) from Report r
            where r.targetType = :targetType and r.targetPublicId = :targetId and r.status = OPEN
              and r.reporter.deletedAt is null and r.reporter.enabled = true
              and r.reporter.createdAt <= :reporterCreatedUntil
            """)
    long countQualifiedOpen(@Param("targetType") ReportTargetType targetType,
                            @Param("targetId") UUID targetId,
                            @Param("reporterCreatedUntil") Instant reporterCreatedUntil);

    @EntityGraph(attributePaths = "reporter")
    @Query("""
            select r from Report r
            where r.status = :status
              and (:targetType = '' or cast(r.targetType as string) = :targetType)
            order by r.createdAt asc
            """)
    Page<Report> search(@Param("status") ReportStatus status, @Param("targetType") String targetType,
                        Pageable pageable);

    /** Denúncias abertas por alvo, para mostrar ao moderador quantas pessoas denunciaram o mesmo conteúdo. */
    @Query("""
            select r.targetPublicId, count(r) from Report r
            where r.status = OPEN and r.targetPublicId in :targetIds
            group by r.targetPublicId
            """)
    List<Object[]> countOpenByTargets(@Param("targetIds") Collection<UUID> targetIds);

    /** Fecha todas as denúncias abertas de um alvo de uma vez. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Report r set r.status = :status, r.resolvedBy = :admin, r.resolvedAt = :now,
                                r.resolutionNote = :note, r.version = r.version + 1
            where r.targetType = :targetType and r.targetPublicId = :targetId and r.status = OPEN
            """)
    int closeAllForTarget(@Param("targetType") ReportTargetType targetType,
                          @Param("targetId") UUID targetId,
                          @Param("status") ReportStatus status,
                          @Param("admin") User admin,
                          @Param("note") String note,
                          @Param("now") Instant now);
}
