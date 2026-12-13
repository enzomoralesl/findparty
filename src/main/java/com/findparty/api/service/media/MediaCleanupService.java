package com.findparty.api.service.media;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.findparty.api.config.AppProperties;
import com.findparty.api.repository.media.MediaReferenceRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Remove uploads órfãos: arquivos enviados via presign que nunca foram associados a um perfil, festa,
 * post ou local (ou cuja referência foi trocada), mais velhos que {@code app.storage.orphan-retention} (24h).
 * A margem evita apagar um upload recém-feito cujo cadastro ainda não foi enviado.
 */
@Service
public class MediaCleanupService {

    private static final Logger log = LoggerFactory.getLogger(MediaCleanupService.class);
    static final int BATCH_SIZE = 500;

    private final StorageService storage;
    private final MediaReferenceRepository references;
    private final AppProperties props;
    private final MeterRegistry meters;
    private final Clock clock;

    public MediaCleanupService(StorageService storage, MediaReferenceRepository references, AppProperties props,
                               MeterRegistry meters, Clock clock) {
        this.storage = storage;
        this.references = references;
        this.props = props;
        this.meters = meters;
        this.clock = clock;
    }

    /** Retorna quantos arquivos foram removidos. */
    @Transactional(readOnly = true)
    public int purgeOrphans() {
        Instant cutoff = clock.instant().minus(props.storage().orphanRetention());
        List<String> batch = new ArrayList<>(BATCH_SIZE);
        int[] removed = {0};
        storage.forEachObjectOlderThan(cutoff, key -> {
            batch.add(key);
            if (batch.size() == BATCH_SIZE) {
                removed[0] += purgeBatch(batch);
                batch.clear();
            }
        });
        if (!batch.isEmpty()) {
            removed[0] += purgeBatch(batch);
        }
        if (removed[0] > 0) {
            log.info("{} upload(s) órfão(s) removido(s)", removed[0]);
            meters.counter("findparty.media.orphans.removed").increment(removed[0]);
        }
        return removed[0];
    }

    private int purgeBatch(List<String> keys) {
        Set<String> referenced = references.findReferenced(keys);
        int removed = 0;
        for (String key : keys) {
            if (referenced.contains(key)) {
                continue;
            }
            try {
                storage.delete(key);
                removed++;
            } catch (RuntimeException e) {
                log.warn("Não foi possível remover o upload órfão {}: {}", key, e.getMessage());
            }
        }
        return removed;
    }
}
