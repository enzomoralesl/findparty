package com.findparty.api.integration.events.ticketmaster;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.findparty.api.config.AppProperties;
import com.findparty.api.config.CoreConfig;
import com.findparty.api.exception.ExternalProviderException;
import com.findparty.api.exception.ExternalProviderException.Kind;
import com.findparty.api.integration.events.EventProvider;
import com.findparty.api.integration.events.EventQuery;
import com.findparty.api.integration.events.ProviderBudget;
import com.findparty.api.integration.events.ProviderPage;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.DateTimeInfo;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Dates;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Embedded;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Event;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.EventEmbedded;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.EventsResponse;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Location;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Named;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.PageInfo;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Venue;
import com.findparty.api.service.sync.SyncMetrics;
import com.findparty.api.support.TestFixtures;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * O provider é criado num contexto Spring mínimo que importa o {@link CoreConfig} real, para o {@code @Retryable}
 * valer como em produção. O cliente HTTP é um mock: nada sai para a rede. Os cenários de retry aguardam a
 * primeira espera do backoff (cerca de 1s cada).
 */
@SpringJUnitConfig(TicketmasterEventProviderTest.Config.class)
class TicketmasterEventProviderTest {

    @Configuration(proxyBeanMethods = false)
    @Import(CoreConfig.class)
    static class Config {
        @Bean
        TicketmasterClient client() {
            return Mockito.mock(TicketmasterClient.class);
        }

        @Bean
        ProviderBudget budget() {
            return Mockito.mock(ProviderBudget.class);
        }

        @Bean
        EventProvider provider(TicketmasterClient client, ProviderBudget budget) {
            AppProperties props = TestFixtures.props();
            return new TicketmasterEventProvider(client, props, new SyncMetrics(new SimpleMeterRegistry()), budget);
        }
    }

    static final Instant FROM = Instant.parse("2026-11-20T00:00:00.123Z");
    static final EventQuery QUERY = new EventQuery("São Paulo", -23.55, -46.63, 30, FROM, FROM.plus(60, ChronoUnit.DAYS));

    @Autowired EventProvider provider;
    @Autowired TicketmasterClient client;
    @Autowired ProviderBudget budget;

    @BeforeEach
    void setUp() {
        Mockito.reset(client, budget);
        when(budget.tryConsume(anyString(), anyInt())).thenReturn(true);
    }

    private static ResponseEntity<EventsResponse> page(List<Event> events, int number, int totalPages) {
        return ResponseEntity.ok(new EventsResponse(new Embedded(events), new PageInfo(100, 250, totalPages, number)));
    }

    private static Event event(String id, boolean withLocation) {
        Venue venue = new Venue("v-" + id, "Arena", null, new Named("São Paulo"),
                withLocation ? new Location("-23.55", "-46.63") : null);
        return new Event(id, "Show " + id, "https://example.com/" + id, null, null, null,
                new Dates(new DateTimeInfo(null, null, "2026-11-21T02:00:00Z"), null, null, null),
                null, null, null, new EventEmbedded(List.of(venue), null));
    }

    private org.mockito.stubbing.OngoingStubbing<ResponseEntity<EventsResponse>> whenSearching() {
        return when(client.searchEvents(anyString(), anyString(), anyString(), anyInt(), anyString(), anyString(),
                anyString(), anyString(), anyInt(), anyInt(), anyString(), anyString()));
    }

    private void verifySearchCalls(int times) {
        verify(client, times(times)).searchEvents(anyString(), anyString(), anyString(), anyInt(), anyString(),
                anyString(), anyString(), anyString(), anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void mapsThePageSeparatesSkippedEventsAndSendsTheQueryWithoutMilliseconds() {
        whenSearching().thenReturn(page(List.of(event("a", true), event("b", false)), 0, 3));

        ProviderPage result = provider.fetch(QUERY, 0);

        assertThat(result.events()).extracting(e -> e.externalId()).containsExactly("a");
        assertThat(result.skipped()).extracting(ProviderPage.Skipped::externalId).containsExactly("b");
        assertThat(result.hasNext()).isTrue();
        assertThat(result.totalElements()).isEqualTo(250);
        verify(client).searchEvents(anyString(), eq("BR"), eq("-23.55000,-46.63000"), eq(30), eq("km"),
                eq("2026-11-20T00:00:00Z"), eq("2027-01-19T00:00:00Z"), eq("music"), eq(100), eq(0), eq("date,asc"),
                eq("*"));
    }

    @Test
    void lastPageHasNoNext() {
        whenSearching().thenReturn(page(List.of(event("a", true)), 2, 3));

        assertThat(provider.fetch(QUERY, 2).hasNext()).isFalse();
    }

    @Test
    void pagesBeyondTheDeepPagingLimitAreNotRequested() {
        ProviderPage result = provider.fetch(QUERY, 10);

        assertThat(result.events()).isEmpty();
        verifyNoInteractions(client, budget);
    }

    @Test
    void serverErrorIsRetriedAndTheNextAttemptSucceeds() {
        whenSearching()
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable",
                        new HttpHeaders(), new byte[0], null))
                .thenReturn(page(List.of(event("a", true)), 0, 1));

        ProviderPage result = provider.fetch(QUERY, 0);

        assertThat(result.events()).hasSize(1);
        verifySearchCalls(2);
        // cada tentativa conta no orçamento diário
        verify(budget, times(2)).tryConsume(TicketmasterMapper.PROVIDER, 4000);
    }

    @Test
    void networkFailureIsRetried() {
        whenSearching()
                .thenThrow(new ResourceAccessException("timeout"))
                .thenReturn(page(List.of(), 0, 1));

        assertThat(provider.fetch(QUERY, 0).events()).isEmpty();
        verifySearchCalls(2);
    }

    @Test
    void rejectedApiKeyAbortsWithoutRetry() {
        whenSearching().thenThrow(HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "Unauthorized",
                new HttpHeaders(), new byte[0], null));

        assertThatThrownBy(() -> provider.fetch(QUERY, 0))
                .isInstanceOf(ExternalProviderException.class)
                .satisfies(e -> assertThat(((ExternalProviderException) e).getKind()).isEqualTo(Kind.AUTH));
        verifySearchCalls(1);
    }

    @Test
    void otherClientErrorsAreNotRetried() {
        whenSearching().thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request",
                new HttpHeaders(), new byte[0], null));

        assertThatThrownBy(() -> provider.fetch(QUERY, 0))
                .isInstanceOf(ExternalProviderException.class)
                .satisfies(e -> assertThat(((ExternalProviderException) e).getKind()).isEqualTo(Kind.CLIENT));
        verifySearchCalls(1);
    }

    @Test
    void exhaustedDailyBudgetStopsBeforeCallingTheApi() {
        when(budget.tryConsume(anyString(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> provider.fetch(QUERY, 0))
                .isInstanceOf(ExternalProviderException.class)
                .hasMessageContaining("Orçamento diário");
        verifyNoInteractions(client);
    }
}
