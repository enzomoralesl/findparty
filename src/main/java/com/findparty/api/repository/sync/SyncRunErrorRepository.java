package com.findparty.api.repository.sync;

import java.util.List;

import com.findparty.api.model.sync.SyncRunError;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SyncRunErrorRepository extends JpaRepository<SyncRunError, Long> {

    List<SyncRunError> findBySyncRunIdOrderByIdAsc(Long syncRunId, Limit limit);
}
