package com.findparty.api.service.sync;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.repository.party.GenreMappingRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.sync.PartyUpsertService.GenreResolver;
import com.findparty.api.service.sync.PartyUpsertService.Outcome;
import com.findparty.api.service.venue.VenueService;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartyUpsertServiceTest {

    static final String PROVIDER = "ticketmaster";
    static final Instant START = NOW.plus(Duration.ofDays(5));
    static final GenreResolver NO_GENRES = new GenreResolver(Map.of(), null);

    @Mock PartyRepository parties;
    @Mock GenreMappingRepository genreMappings;
    @Mock GenreRepository genres;
    @Mock VenueService venueService;
    @Mock ApplicationEventPublisher events;

    PartyUpsertService service;

    @BeforeEach
    void setUp() {
        service = new PartyUpsertService(parties, genreMappings, genres, venueService, events, fixedClock());
    }

    private static ExternalEvent event(ExternalEvent.Status status, Instant start, @Nullable String min,
                                       @Nullable String max, boolean adultsOnly) {
        return new ExternalEvent(PROVIDER, "tm-1", "Show", null, start, start.plus(Duration.ofHours(6)),
                "America/Sao_Paulo", null, "Arena", null, "São Paulo", -23.55, -46.63,
                min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max),
                min == null && max == null ? null : "BRL", List.of(), List.of("Banda A"), adultsOnly,
                "https://example.com/tm-1", List.of(), status);
    }

    private static ExternalEvent active() {
        return event(ExternalEvent.Status.ACTIVE, START, "50", "120", true);
    }

    /** Festa já importada, como a execução anterior a deixou. */
    private Party imported() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());
        service.upsert(active(), NO_GENRES);
        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        Party created = saved.getValue();
        created.assignIdForTesting(30);
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.of(created));
        return created;
    }

    @Test
    void newEventIsCreatedPublishedWithLineup() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());

        Outcome outcome = service.upsert(active(), NO_GENRES);

        assertThat(outcome).isEqualTo(Outcome.CREATED);
        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        Party party = saved.getValue();
        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        assertThat(party.getPriceType()).isEqualTo(PriceType.PAID);
        assertThat(party.getAgeRating()).isEqualTo(AgeRating.DEZOITO);
        assertThat(party.getLineup()).containsExactly("Banda A");
        assertThat(party.getLastSyncedAt()).isEqualTo(NOW);
        verifyNoInteractions(events);
    }

    @Test
    void eventWithoutPriceIsUnknownNotFreeAndAgeRatingIsNotAssumed() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());

        service.upsert(event(ExternalEvent.Status.ACTIVE, START, null, null, false), NO_GENRES);

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        assertThat(saved.getValue().getPriceType()).isEqualTo(PriceType.UNKNOWN);
        assertThat(saved.getValue().isFree()).isFalse();
        assertThat(saved.getValue().getAgeRating()).isEqualTo(AgeRating.NAO_INFORMADA);
    }

    @Test
    void priceTypeComesFromTheHighestValue() {
        assertThat(PartyUpsertService.priceType(null, null)).isEqualTo(PriceType.UNKNOWN);
        assertThat(PartyUpsertService.priceType(BigDecimal.ZERO, BigDecimal.ZERO)).isEqualTo(PriceType.FREE);
        assertThat(PartyUpsertService.priceType(BigDecimal.ZERO, new BigDecimal("30"))).isEqualTo(PriceType.PAID);
        assertThat(PartyUpsertService.priceType(new BigDecimal("30"), null)).isEqualTo(PriceType.PAID);
    }

    @Test
    void eventWithVenueIdIsPlacedAtTheImportedVenue() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());
        ExternalEvent e = active();
        ExternalEvent withVenue = new ExternalEvent(e.provider(), e.externalId(), e.title(), e.description(),
                e.startsAt(), e.endsAt(), e.timezone(), "venue-9", e.venueName(), e.address(), e.city(), e.latitude(),
                e.longitude(), e.priceMin(), e.priceMax(), e.currency(), e.genreNames(), e.lineup(), e.adultsOnly(),
                e.ticketUrl(), e.imageUrls(), e.status());
        var venue = com.findparty.api.model.venue.Venue.imported(PROVIDER, "venue-9");
        venue.place("Arena", null, "São Paulo", "sao paulo", com.findparty.api.util.GeoUtils.point(-23.55, -46.63));
        when(venueService.upsertImported(PROVIDER, "venue-9", "Arena", null, "São Paulo", -23.55, -46.63))
                .thenReturn(venue);
        when(parties.save(any())).thenAnswer(inv -> {
            Party p = inv.getArgument(0);
            p.assignIdForTesting(41);
            return p;
        });

        service.upsert(withVenue, NO_GENRES);

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        assertThat(saved.getValue().getVenue()).isSameAs(venue);
        assertThat(saved.getValue().getVenueName()).isEqualTo("Arena");
    }

    @Test
    void unchangedEventIsUpdatedSilently() {
        Party party = imported();

        Outcome outcome = service.upsert(active(), NO_GENRES);

        assertThat(outcome).isEqualTo(Outcome.UPDATED);
        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        verifyNoInteractions(events);
    }

    @Test
    void postponedAtTheProviderPostponesThePartyAndWarnsTheAudience() {
        Party party = imported();

        service.upsert(event(ExternalEvent.Status.POSTPONED, START, "50", "120", true), NO_GENRES);

        assertThat(party.getStatus()).isEqualTo(PartyStatus.ADIADA);
        verify(events).publishEvent(new DomainEvent.PartyPostponed(DomainEvent.SYSTEM, 30L));
    }

    @Test
    void activeAgainWithANewDateReschedulesThePostponedParty() {
        Party party = imported();
        party.postpone("Adiada pelo provedor");
        Instant newStart = START.plus(Duration.ofDays(30));

        service.upsert(event(ExternalEvent.Status.ACTIVE, newStart, "50", "120", true), NO_GENRES);

        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        assertThat(party.getStartsAt()).isEqualTo(newStart);
        verify(events).publishEvent(new DomainEvent.PartyRescheduled(DomainEvent.SYSTEM, 30L));
        verify(events, never()).publishEvent(any(DomainEvent.PartyScheduleChanged.class));
    }

    @Test
    void cancelledAtTheProviderCancelsAndWarnsOnlyOnce() {
        Party party = imported();
        ExternalEvent cancelled = event(ExternalEvent.Status.CANCELLED, START, "50", "120", true);

        service.upsert(cancelled, NO_GENRES);
        service.upsert(cancelled, NO_GENRES);

        assertThat(party.getStatus()).isEqualTo(PartyStatus.CANCELADA);
        verify(events).publishEvent(new DomainEvent.PartyCancelled(DomainEvent.SYSTEM, 30L));
    }

    /** Mesma regra da edição manual: mudar a data é remarcação (PARTY_RESCHEDULED), não mudança de local. */
    @Test
    void dateChangeAtTheProviderIsAReschedule() {
        Party party = imported();
        Instant newStart = START.plus(Duration.ofDays(1));

        service.upsert(event(ExternalEvent.Status.ACTIVE, newStart, "50", "120", true), NO_GENRES);

        assertThat(party.getStartsAt()).isEqualTo(newStart);
        verify(events).publishEvent(new DomainEvent.PartyRescheduled(DomainEvent.SYSTEM, 30L));
        verify(events, never()).publishEvent(any(DomainEvent.PartyScheduleChanged.class));
    }

    @Test
    void placeChangeAtTheProviderWarnsTheAudienceAsAVenueChange() {
        Party party = imported();
        ExternalEvent e = active();
        ExternalEvent moved = new ExternalEvent(e.provider(), e.externalId(), e.title(), e.description(),
                e.startsAt(), e.endsAt(), e.timezone(), null, "Outra Arena", e.address(), e.city(), -23.60,
                -46.70, e.priceMin(), e.priceMax(), e.currency(), e.genreNames(), e.lineup(), e.adultsOnly(),
                e.ticketUrl(), e.imageUrls(), e.status());

        service.upsert(moved, NO_GENRES);

        assertThat(party.getVenueName()).isEqualTo("Outra Arena");
        verify(events).publishEvent(new DomainEvent.PartyScheduleChanged(DomainEvent.SYSTEM, 30L,
                "Local alterado pelo provedor"));
        verify(events, never()).publishEvent(any(DomainEvent.PartyRescheduled.class));
    }

    /** O evento num local do provedor (com id), que vira um local cadastrado. */
    private ExternalEvent atRegisteredVenue(ExternalEvent e) {
        var venue = com.findparty.api.model.venue.Venue.imported(PROVIDER, "venue-9");
        venue.place("Arena", null, "São Paulo", "sao paulo", com.findparty.api.util.GeoUtils.point(-23.55, -46.63));
        when(venueService.upsertImported(PROVIDER, "venue-9", "Arena", null, "São Paulo", -23.55, -46.63))
                .thenReturn(venue);
        return new ExternalEvent(e.provider(), e.externalId(), e.title(), e.description(),
                e.startsAt(), e.endsAt(), e.timezone(), "venue-9", e.venueName(), e.address(), e.city(), e.latitude(),
                e.longitude(), e.priceMin(), e.priceMax(), e.currency(), e.genreNames(), e.lineup(), e.adultsOnly(),
                e.ticketUrl(), e.imageUrls(), e.status());
    }

    @Test
    void newPartyAtARegisteredVenueWarnsTheVenueFollowers() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());
        when(parties.save(any())).thenAnswer(inv -> {
            Party p = inv.getArgument(0);
            p.assignIdForTesting(40);
            return p;
        });

        service.upsert(atRegisteredVenue(active()), NO_GENRES);

        verify(events).publishEvent(new DomainEvent.PartyPublished(DomainEvent.SYSTEM, 40L));
    }

    @Test
    void newPartyAtARegisteredVenueThatAlreadyEndedWarnsNobody() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());

        service.upsert(atRegisteredVenue(event(ExternalEvent.Status.ACTIVE, NOW.minus(Duration.ofDays(2)),
                "50", "120", true)), NO_GENRES);

        verifyNoInteractions(events);
    }

    @Test
    void newPartyCancelledAtTheProviderWarnsNobody() {
        when(parties.findByProviderAndExternalId(PROVIDER, "tm-1")).thenReturn(Optional.empty());

        service.upsert(atRegisteredVenue(event(ExternalEvent.Status.CANCELLED, START, "50", "120", true)), NO_GENRES);

        verifyNoInteractions(events);
    }

    @Test
    void lockedPartyIsNotOverwritten() {
        Party party = imported();
        party.setTitle("Título corrigido pelo admin");
        party.lockSync();

        Outcome outcome = service.upsert(event(ExternalEvent.Status.CANCELLED, START, null, null, false), NO_GENRES);

        assertThat(outcome).isEqualTo(Outcome.LOCKED);
        assertThat(party.getTitle()).isEqualTo("Título corrigido pelo admin");
        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        verify(events, never()).publishEvent(any());
    }
}
