package com.findparty.api.scheduler;

import com.findparty.api.service.sync.PartySyncService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sincronização periódica de festas com os provedores externos (cron em app.sync.cron). */
@Component
@ConditionalOnProperty(name = "app.sync.enabled", havingValue = "true")
public class PartySyncScheduler {

    private final PartySyncService syncService;

    public PartySyncScheduler(PartySyncService syncService) {
        this.syncService = syncService;
    }

    @Scheduled(cron = "${app.sync.cron}", zone = "${app.default-timezone}")
    public void sync() {
        syncService.runScheduled();
    }
}
