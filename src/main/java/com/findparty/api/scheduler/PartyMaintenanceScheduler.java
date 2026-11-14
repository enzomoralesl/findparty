package com.findparty.api.scheduler;

import java.util.concurrent.TimeUnit;

import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.media.MediaCleanupService;
import com.findparty.api.service.party.PartyMaintenanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Jobs de manutenção. São idempotentes (UPDATE/DELETE em lote), então rodar em mais de uma instância não
 * causa inconsistência.
 */
@Component
public class PartyMaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(PartyMaintenanceScheduler.class);

    private final PartyMaintenanceService maintenance;
    private final RefreshTokenService refreshTokens;
    private final MediaCleanupService mediaCleanup;

    public PartyMaintenanceScheduler(PartyMaintenanceService maintenance, RefreshTokenService refreshTokens,
                                     MediaCleanupService mediaCleanup) {
        this.maintenance = maintenance;
        this.refreshTokens = refreshTokens;
        this.mediaCleanup = mediaCleanup;
    }

    /** PUBLICADA → ENCERRADA quando ends_at passa. */
    @Scheduled(fixedDelay = 10, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void closeEndedParties() {
        maintenance.closeEndedParties();
    }

    /** Recalcula o score de "em alta". */
    @Scheduled(fixedDelay = 15, initialDelay = 2, timeUnit = TimeUnit.MINUTES)
    public void recomputeTrending() {
        int n = maintenance.recomputeTrending();
        log.debug("Trending recalculado para {} festas", n);
    }

    /** Limpeza diária: refresh tokens expirados, atividades antigas do feed e uploads órfãos. */
    @Scheduled(cron = "0 30 4 * * *", zone = "${app.default-timezone}")
    public void cleanup() {
        int tokens = refreshTokens.deleteExpired();
        int activities = maintenance.purgeOldActivities();
        int orphans = mediaCleanup.purgeOrphans();
        log.info("Limpeza: {} refresh tokens expirados, {} atividades antigas, {} uploads órfãos removidos",
                tokens, activities, orphans);
    }
}
