package com.findparty.api.service.party;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.findparty.api.config.AppProperties;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.repository.feed.ActivityRepository;
import com.findparty.api.repository.notification.NotificationRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.sync.ProviderUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tarefas periódicas: encerrar as festas que terminaram, recalcular "em alta", lembrar quem marcou "vou" e
 * limpar dados antigos (feed, notificações, uso de provedores).
 */
@Service
public class PartyMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(PartyMaintenanceService.class);
    static final Duration ACTIVITY_RETENTION = Duration.ofDays(90);
    static final Duration NOTIFICATION_RETENTION = Duration.ofDays(90);
    static final int PROVIDER_USAGE_RETENTION_DAYS = 30;

    private final PartyRepository parties;
    private final ActivityRepository activities;
    private final NotificationRepository notifications;
    private final ProviderUsageRepository providerUsage;
    private final AppProperties props;
    private final Clock clock;

    public PartyMaintenanceService(PartyRepository parties, ActivityRepository activities,
                                   NotificationRepository notifications, ProviderUsageRepository providerUsage,
                                   AppProperties props, Clock clock) {
        this.parties = parties;
        this.activities = activities;
        this.notifications = notifications;
        this.providerUsage = providerUsage;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public int closeEndedParties() {
        int n = parties.markEnded(clock.instant(), PartyStatus.PUBLICADA, PartyStatus.ENCERRADA);
        if (n > 0) {
            log.info("{} festa(s) marcadas como ENCERRADA", n);
        }
        return n;
    }

    @Transactional
    public int recomputeTrending() {
        parties.resetTrending();
        return parties.recomputeTrending();
    }

    /** Lembra, uma única vez, quem marcou "vou" em festas que começam dentro de {@code reminder-lead}. */
    @Transactional
    public int sendReminders() {
        Instant now = clock.instant();
        return notifications.remindUpcoming(now, now.plus(props.attendance().reminderLead()));
    }

    @Transactional
    public int purgeOldActivities() {
        return activities.deleteOlderThan(clock.instant().minus(ACTIVITY_RETENTION));
    }

    @Transactional
    public int purgeOldNotifications() {
        return notifications.deleteOlderThan(clock.instant().minus(NOTIFICATION_RETENTION));
    }

    public int purgeProviderUsage() {
        return providerUsage.deleteBefore(LocalDate.now(clock.withZone(ZoneOffset.UTC))
                .minusDays(PROVIDER_USAGE_RETENTION_DAYS));
    }
}
