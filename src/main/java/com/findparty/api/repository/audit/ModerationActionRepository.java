package com.findparty.api.repository.audit;

import com.findparty.api.model.audit.ModerationAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ModerationActionRepository extends JpaRepository<ModerationAction, Long> {

    /** String vazia = sem filtro. */
    @EntityGraph(attributePaths = "actor")
    @Query("""
            select m from ModerationAction m
            where (:action = '' or cast(m.action as string) = :action)
              and (:targetType = '' or m.targetType = :targetType)
            order by m.createdAt desc, m.id desc
            """)
    Page<ModerationAction> search(@Param("action") String action, @Param("targetType") String targetType,
                                  Pageable pageable);
}
