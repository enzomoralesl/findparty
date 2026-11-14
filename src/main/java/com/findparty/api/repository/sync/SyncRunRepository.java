package com.findparty.api.repository.sync;

import java.time.Instant;

import com.findparty.api.model.sync.SyncRun;
import com.findparty.api.model.sync.SyncRunStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SyncRunRepository extends JpaRepository<SyncRun, Long> {

    @Query("""
            select r from SyncRun r
            where (:provider = '' or r.provider = :provider)
              and (:status = '' or cast(r.status as string) = :status)
            order by r.startedAt desc
            """)
    Page<SyncRun> search(@Param("provider") String provider, @Param("status") String status, Pageable pageable);

    /** Execuções presas em RUNNING (instância caiu no meio) são marcadas como FAILED. */
    @Modifying
    @Query("""
            update SyncRun r set r.status = :failed, r.finishedAt = :now, r.errorMessage = 'Execução abandonada (timeout)'
            where r.status = :running and r.startedAt < :startedBefore
            """)
    int failStale(@Param("startedBefore") Instant startedBefore,
                  @Param("now") Instant now,
                  @Param("running") SyncRunStatus running,
                  @Param("failed") SyncRunStatus failed);
}
