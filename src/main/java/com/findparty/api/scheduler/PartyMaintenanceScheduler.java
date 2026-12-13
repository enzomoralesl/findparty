package com.findparty.api.scheduler;

import java.util.concurrent.TimeUnit;

import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.auth.UserTokenService;
import com.findparty.api.service.media.MediaCleanupService;
import com.findparty.api.service.party.PartyMaintenanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Jobs de manutenção. São idempotentes (UPDATE/DELETE em lote), então rodar em mais de uma instância não
 * causa inconsistência; o lembrete marca cada presença como lembrada na mesma instrução em que cria a
 * notificação, então não se repete.
 */
@Component
public class PartyMaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(PartyMaintenanceScheduler.class);

    private final PartyMaintenanceService maintenance;
    private final RefreshTokenService refreshTokens;
    private final UserTokenService userTokens;
    private final MediaCleanupService mediaCleanup;

    public PartyMaintenanceScheduler(PartyMaintenanceService maintenance, RefreshTokenService refreshTokens,
                                     UserTokenService userTokens, MediaCleanupService mediaCleanup) {
        this.maintenance = maintenance;
        this.refreshTokens = refreshTokens;
        this.userTokens = userTokens;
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

    /** Lembrete para quem marcou "vou" em festas que começam nas próximas horas. */
    @Scheduled(fixedDelay = 15, initialDelay = 3, timeUnit = TimeUnit.MINUTES)
    public void sendReminders() {
        int n = maintenance.sendReminders();
        if (n > 0) {
            log.info("{} lembrete(s) de festa enviados", n);
        }
    }

    /** Limpeza diária de dados expirados ou antigos. */
    @Scheduled(cron = "0 30 4 * * *", zone = "${app.default-timezone}")
    public void cleanup() {
        int refresh = refreshTokens.deleteExpired();
        int tokens = userTokens.deleteExpired();
        int activities = maintenance.purgeOldActivities();
        int notifications = maintenance.purgeOldNotifications();
        int usage = maintenance.purgeProviderUsage();
        int orphans = mediaCleanup.purgeOrphans();
        log.info("Limpeza: {} refresh tokens, {} tokens de e-mail, {} atividades, {} notificações, "
                        + "{} registros de uso de provedor, {} uploads órfãos",
                refresh, tokens, activities, notifications, usage, orphans);
    }
}
