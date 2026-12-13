package com.findparty.api.integration;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.findparty.api.integration.events.EventProvider;
import com.findparty.api.integration.events.EventQuery;
import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.integration.events.ProviderPage;
import com.findparty.api.model.sync.SyncRun;
import com.findparty.api.model.sync.SyncRunStatus;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.sync.SyncRunRepository;
import com.findparty.api.service.sync.PartySyncService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/** Rodar o sync duas vezes não duplica festas: 2 criadas na 1ª execução, 0 criadas e 2 atualizadas na 2ª. */
@Import(SyncIdempotencyIntegrationTest.FakeProviderConfig.class)
class SyncIdempotencyIntegrationTest extends AbstractIntegrationTest {

    static final String PROVIDER = "fake";

    @TestConfiguration
    static class FakeProviderConfig {
        @Bean
        EventProvider fakeProvider() {
            Instant start = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            List<ExternalEvent> events = List.of(
                    event("ext-1", "Festa A", start),
                    event("ext-2", "Festa B", start.plus(1, ChronoUnit.DAYS)));
            return new EventProvider() {
                @Override
                public String id() {
                    return PROVIDER;
                }

                @Override
                public boolean isEnabled() {
                    return true;
                }

                @Override
                public ProviderPage fetch(EventQuery query, int page) {
                    return new ProviderPage(events, List.of(), false, events.size());
                }
            };
        }

        private static ExternalEvent event(String id, String title, Instant start) {
            return new ExternalEvent(PROVIDER, id, title, null, start, start.plus(6, ChronoUnit.HOURS),
                    "America/Sao_Paulo", "venue-1", "Arena", null, "São Paulo", -23.55, -46.63,
                    new BigDecimal("50"), new BigDecimal("120"), "BRL", List.of("techno"), List.of("DJ Ana"), true,
                    "https://example.com/" + id, List.of(), ExternalEvent.Status.ACTIVE);
        }
    }

    @Autowired PartySyncService syncService;
    @Autowired PartyRepository parties;
    @Autowired SyncRunRepository runs;

    @Test
    void secondRunUpdatesWithoutDuplicating() {
        syncService.runScheduled();
        syncService.runScheduled();

        assertThat(parties.findByProviderAndExternalId(PROVIDER, "ext-1")).isPresent();
        assertThat(parties.findByProviderAndExternalId(PROVIDER, "ext-2")).isPresent();

        List<SyncRun> fakeRuns = runs.findAll(Sort.by("id")).stream()
                .filter(r -> r.getProvider().equals(PROVIDER))
                .toList();
        assertThat(fakeRuns).hasSize(2);
        assertThat(fakeRuns.get(0).getCreated()).isEqualTo(2);
        assertThat(fakeRuns.get(1).getCreated()).isZero();
        // cada cidade configurada devolve os mesmos 2 eventos: tudo vira atualização, nada é criado
        assertThat(fakeRuns.get(1).getUpdated()).isPositive();
        assertThat(parties.findAll().stream().filter(p -> PROVIDER.equals(p.getProvider()))).hasSize(2);
        assertThat(fakeRuns).allMatch(r -> r.getStatus() == SyncRunStatus.SUCCESS);
    }
}
