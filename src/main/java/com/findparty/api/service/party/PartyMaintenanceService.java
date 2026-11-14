package com.findparty.api.service.party;

import java.time.Clock;
import java.time.Duration;

import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.repository.feed.ActivityRepository;
import com.findparty.api.repository.party.PartyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tarefas periódicas sobre festas: encerrar as que terminaram, recalcular "em alta", limpar o feed. */
@Service
public class PartyMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(PartyMaintenanceService.class);
    static final Duration ACTIVITY_RETENTION = Duration.ofDays(90);

    private final PartyRepository parties;
    private final ActivityRepository activities;
    private final Clock clock;

    public PartyMaintenanceService(PartyRepository parties, ActivityRepository activities, Clock clock) {
        this.parties = parties;
        this.activities = activities;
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

    @Transactional
    public int purgeOldActivities() {
        return activities.deleteOlderThan(clock.instant().minus(ACTIVITY_RETENTION));
    }
}
