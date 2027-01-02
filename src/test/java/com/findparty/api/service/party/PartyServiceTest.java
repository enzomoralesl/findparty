package com.findparty.api.service.party;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.dto.request.party.CancelPartyRequest;
import com.findparty.api.dto.request.party.PartyCreateRequest;
import com.findparty.api.dto.request.party.PartyUpdateRequest;
import com.findparty.api.dto.request.party.PostponePartyRequest;
import com.findparty.api.dto.request.party.RepeatPartyRequest;
import com.findparty.api.dto.request.party.ReschedulePartyRequest;
import com.findparty.api.exception.ApiException;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.interaction.PartyLikeRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.media.MediaService;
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
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartyServiceTest {

    static final Instant START = NOW.plus(Duration.ofDays(10));
    static final Instant END = START.plus(Duration.ofHours(6));

    @Mock PartyRepository parties;
    @Mock GenreRepository genres;
    @Mock UserRepository users;
    @Mock PartyLikeRepository likes;
    @Mock FavoriteRepository favorites;
    @Mock AttendanceRepository attendances;
    @Mock RatingRepository ratings;
    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock VenueService venueService;
    @Mock MediaService media;
    @Mock AuditService audit;
    @Mock PartyMapper mapper;
    @Mock ApplicationEventPublisher events;

    PartyService service;
    User organizer;
    User admin;
    User stranger;

    @BeforeEach
    void setUp() {
        organizer = user(1, "org", Role.ORGANIZER);
        admin = user(2, "admin", Role.ADMIN);
        stranger = user(3, "outro", Role.ORGANIZER);
        OrganizerPolicy organizers = new OrganizerPolicy();
        service = new PartyService(parties, genres, users, likes, favorites, attendances, ratings,
                new PartyLookup(parties, organizers), organizers,
                visibility(blocks, follows), currentUser(organizer, admin, stranger), venueService, media, audit,
                mapper, events, props(), fixedClock());
        lenient().when(genres.findBySlugIn(any())).thenReturn(List.of(new Genre("techno", "Techno")));
        lenient().when(parties.save(any())).thenAnswer(inv -> {
            Party p = inv.getArgument(0);
            if (p.isNew()) {
                p.assignIdForTesting(500 + savedCount++);
            }
            return p;
        });
    }

    int savedCount;

    private Party existing(Party party) {
        when(parties.findByPublicId(party.getPublicId())).thenReturn(Optional.of(party));
        return party;
    }

    private Party published() {
        return existing(party(10, organizer, START, Duration.ofHours(6)));
    }

    private Party draft() {
        Party draft = Party.manual(organizer);
        draft.assignIdForTesting(11);
        draft.setTitle("Rascunho");
        draft.setStartsAt(START);
        draft.setEndsAt(END);
        draft.placeAt("Clube", null, "São Paulo", "sao paulo", com.findparty.api.util.GeoUtils.point(-23.55, -46.63));
        draft.setPrice(PriceType.FREE, null, null, "BRL");
        draft.setAgeRating(AgeRating.DEZOITO);
        return existing(draft);
    }

    private static PartyCreateRequest createRequest(PriceType pricing, @Nullable String min, @Nullable String max) {
        return createRequest(pricing, min, max, AgeRating.DEZOITO, null, "Galpão");
    }

    private static PartyCreateRequest createRequest(PriceType pricing, @Nullable String min, @Nullable String max,
                                                    AgeRating ageRating, @Nullable UUID venueId,
                                                    @Nullable String venueName) {
        boolean inline = venueName != null;
        return new PartyCreateRequest("Rave", null, START, END, null, venueId, venueName, null,
                inline ? "São Paulo" : null, inline ? -23.55 : null, inline ? -46.63 : null,
                pricing, min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), null,
                ageRating, null, List.of("techno"), null, List.of(" DJ Ana ", "DJ Ana", "Banda B"), true);
    }

    private static PartyUpdateRequest priceUpdate(@Nullable PriceType pricing, @Nullable String min, @Nullable String max) {
        return new PartyUpdateRequest(null, null, null, null, null, null, null, null, null, null, null,
                pricing, min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), null,
                null, null, null, null, null);
    }

    private static PartyUpdateRequest titleUpdate(String title) {
        return new PartyUpdateRequest(title, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    private static String codeOf(Throwable t) {
        return ((ApiException) t).getCode();
    }

    // ---------------- criação e preço ----------------

    @Test
    void createStoresPricingLineupAndPublishes() {
        service.create(principal(organizer), createRequest(PriceType.PAID, "40", "80"));

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        Party party = saved.getValue();
        assertThat(party.getPriceType()).isEqualTo(PriceType.PAID);
        assertThat(party.getPriceMin()).isEqualByComparingTo("40");
        assertThat(party.isFree()).isFalse();
        assertThat(party.getLineup()).containsExactly("DJ Ana", "Banda B");
        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        verify(events).publishEvent(new DomainEvent.PartyPublished(1L, party.getId()));
    }

    @Test
    void unknownPriceIsNotFree() {
        service.create(principal(organizer), createRequest(PriceType.UNKNOWN, null, null));

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties).save(saved.capture());
        assertThat(saved.getValue().getPriceType()).isEqualTo(PriceType.UNKNOWN);
        assertThat(saved.getValue().isFree()).isFalse();
    }

    @Test
    void paidPartyNeedsAPrice() {
        assertThatThrownBy(() -> service.create(principal(organizer), createRequest(PriceType.PAID, null, null)))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("price-required"));
        assertThatThrownBy(() -> service.create(principal(organizer), createRequest(PriceType.PAID, "0", "0")))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("invalid-price"));
        verify(parties, never()).save(any());
    }

    @Test
    void freePartyDoesNotAcceptPrices() {
        assertThatThrownBy(() -> service.create(principal(organizer), createRequest(PriceType.FREE, "10", null)))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("price-not-allowed"));
    }

    @Test
    void manualPartyMustInformTheAgeRating() {
        assertThatThrownBy(() -> service.create(principal(organizer),
                createRequest(PriceType.FREE, null, null, AgeRating.NAO_INFORMADA, null, "Galpão")))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("age-rating-required"));
    }

    @Test
    void placeIsEitherARegisteredVenueOrInlineData() {
        assertThatThrownBy(() -> service.create(principal(organizer),
                createRequest(PriceType.FREE, null, null, AgeRating.DEZOITO, null, null)))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("venue-required"));
        assertThatThrownBy(() -> service.create(principal(organizer),
                createRequest(PriceType.FREE, null, null, AgeRating.DEZOITO, UUID.randomUUID(), "Galpão")))
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("venue-conflict"));
    }

    // ---------------- edição ----------------

    @Test
    void updateCanClearThePrice() {
        Party party = published();
        party.setPrice(PriceType.PAID, new BigDecimal("40"), new BigDecimal("80"), "BRL");

        service.update(principal(organizer), party.getPublicId(), priceUpdate(PriceType.UNKNOWN, null, null));

        assertThat(party.getPriceType()).isEqualTo(PriceType.UNKNOWN);
        assertThat(party.getPriceMin()).isNull();
        assertThat(party.getPriceMax()).isNull();
    }

    @Test
    void updateWithOnlyOnePriceKeepsTheOther() {
        Party party = published();
        party.setPrice(PriceType.PAID, new BigDecimal("40"), new BigDecimal("80"), "BRL");

        service.update(principal(organizer), party.getPublicId(), priceUpdate(null, null, "100"));

        assertThat(party.getPriceType()).isEqualTo(PriceType.PAID);
        assertThat(party.getPriceMin()).isEqualByComparingTo("40");
        assertThat(party.getPriceMax()).isEqualByComparingTo("100");
    }

    @Test
    void sendingPaidWithOnlyOnePriceReplacesBoth() {
        Party party = published();
        party.setPrice(PriceType.PAID, new BigDecimal("40"), new BigDecimal("80"), "BRL");

        service.update(principal(organizer), party.getPublicId(), priceUpdate(PriceType.PAID, "50", null));

        assertThat(party.getPriceMin()).isEqualByComparingTo("50");
        assertThat(party.getPriceMax()).isNull();
    }

    @Test
    void anEmptyTicketUrlIsValidAndClearsTheLink() {
        Party party = published();
        party.setTicketUrl("https://ingressos.dev/1");
        PartyUpdateRequest empty = new PartyUpdateRequest(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, "", null, null, null);
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(empty)).isEmpty();
        }

        service.update(principal(organizer), party.getPublicId(), empty);

        assertThat(party.getTicketUrl()).isNull();
    }

    @Test
    void sendingAPriceTurnsAFreePartyIntoPaid() {
        Party party = published();

        service.update(principal(organizer), party.getPublicId(), priceUpdate(null, "30", null));

        assertThat(party.getPriceType()).isEqualTo(PriceType.PAID);
        assertThat(party.getPriceMin()).isEqualByComparingTo("30");
    }

    @Test
    void ownerEditIsNotAuditedButAdminEditIs() {
        Party party = published();

        service.update(principal(organizer), party.getPublicId(), titleUpdate("Novo nome"));
        verify(audit, never()).record(any(), any(), any(), any(), any());

        service.update(principal(admin), party.getPublicId(), titleUpdate("Nome do admin"));
        verify(audit).record(admin, ModerationActionType.PARTY_EDITED, "PARTY", party.getPublicId(), null);
    }

    @Test
    void editingAnImportedPartyLocksTheSync() {
        Party imported = Party.imported("ticketmaster", "tm-1");
        imported.assignIdForTesting(20);
        imported.setTitle("Show");
        imported.setStartsAt(START);
        imported.setEndsAt(END);
        imported.placeAt("Arena", null, "São Paulo", "sao paulo", com.findparty.api.util.GeoUtils.point(-23.55, -46.63));
        imported.setPrice(PriceType.UNKNOWN, null, null, "BRL");
        imported.publish();
        existing(imported);

        service.update(principal(admin), imported.getPublicId(), titleUpdate("Show (corrigido)"));

        assertThat(imported.isSyncLocked()).isTrue();
        assertThatThrownBy(() -> service.update(principal(organizer), imported.getPublicId(), titleUpdate("x")))
                .isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void anotherOrganizerCannotEdit() {
        Party party = published();

        assertThatThrownBy(() -> service.update(principal(stranger), party.getPublicId(), titleUpdate("x")))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(party.getTitle()).isEqualTo("Festa 10");
    }

    // ---------------- organizador rebaixado ----------------

    @Test
    void demotedOrganizerCannotPublishAnOldDraft() {
        Party draft = draft();
        organizer.setRole(Role.USER);

        assertThatThrownBy(() -> service.publish(principal(organizer), draft.getPublicId()))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(draft.getStatus()).isEqualTo(PartyStatus.RASCUNHO);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void demotedOrganizerLosesEveryPowerAndThePartyStaysPublishedUnderAdmin() {
        Party party = published();
        Party draft = draft();
        organizer.setRole(Role.USER);

        assertThatThrownBy(() -> service.cancel(principal(organizer), party.getPublicId(),
                new CancelPartyRequest("não vou mais organizar")))
                .isInstanceOf(ForbiddenActionException.class);
        assertThatThrownBy(() -> service.deleteDraft(principal(organizer), draft.getPublicId()))
                .isInstanceOf(ForbiddenActionException.class);
        assertThatThrownBy(() -> service.update(principal(organizer), party.getPublicId(), titleUpdate("x")))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        verify(parties, never()).delete(any());

        // a festa passa a ser gerida pelo ADMIN
        service.update(principal(admin), party.getPublicId(), titleUpdate("Gerida pela administração"));
        assertThat(party.getTitle()).isEqualTo("Gerida pela administração");
    }

    @Test
    void organizerPromotedAgainRegainsPowerOverTheSameParty() {
        Party party = published();
        organizer.setRole(Role.USER);
        organizer.setRole(Role.ORGANIZER);

        service.update(principal(organizer), party.getPublicId(), titleUpdate("De volta"));

        assertThat(party.getTitle()).isEqualTo("De volta");
    }

    @Test
    void suspendedPartyIsReadOnlyForItsOwnerButCanBeCancelled() {
        Party party = published();
        party.suspend("Organizador suspenso");

        assertThatThrownBy(() -> service.update(principal(organizer), party.getPublicId(), titleUpdate("x")))
                .isInstanceOf(ConflictException.class);
        service.cancel(principal(admin), party.getPublicId(), new CancelPartyRequest("organizador banido"));
        assertThat(party.getStatus()).isEqualTo(PartyStatus.CANCELADA);
    }

    // ---------------- ciclo de vida ----------------

    @Test
    void cancelStoresTheReasonAndWarnsTheAudience() {
        Party party = published();

        service.cancel(principal(organizer), party.getPublicId(), new CancelPartyRequest("  chuva  "));

        assertThat(party.getStatus()).isEqualTo(PartyStatus.CANCELADA);
        assertThat(party.getStatusReason()).isEqualTo("chuva");
        verify(events).publishEvent(new DomainEvent.PartyCancelled(1L, 10L));
        verify(audit, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void cancelByAdminIsAudited() {
        Party party = published();

        service.cancel(principal(admin), party.getPublicId(), new CancelPartyRequest("evento irregular"));

        verify(audit).record(admin, ModerationActionType.PARTY_CANCELLED, "PARTY", party.getPublicId(),
                "evento irregular");
    }

    @Test
    void draftIsNotCancelled() {
        Party draft = draft();

        assertThatThrownBy(() -> service.cancel(principal(organizer), draft.getPublicId(), new CancelPartyRequest(null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("exclua o rascunho");
    }

    @Test
    void postponeKeepsThePartyAliveWithoutADate() {
        Party party = published();

        service.postpone(principal(organizer), party.getPublicId(), new PostponePartyRequest("problema no local"));

        assertThat(party.getStatus()).isEqualTo(PartyStatus.ADIADA);
        assertThat(party.getStatusReason()).isEqualTo("problema no local");
        verify(events).publishEvent(new DomainEvent.PartyPostponed(1L, 10L));
    }

    @Test
    void onlyPublishedPartiesArePostponed() {
        Party draft = draft();

        assertThatThrownBy(() -> service.postpone(principal(organizer), draft.getPublicId(), new PostponePartyRequest(null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void postponedPartyDatesChangeOnlyThroughReschedule() {
        Party party = published();
        party.postpone(null);
        PartyUpdateRequest newDates = new PartyUpdateRequest(null, null, START.plus(Duration.ofDays(7)),
                END.plus(Duration.ofDays(7)), null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);

        assertThatThrownBy(() -> service.update(principal(organizer), party.getPublicId(), newDates))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("party-postponed"));
    }

    @Test
    void rescheduleBringsThePartyBackWithTheNewDate() {
        Party party = published();
        party.postpone("chuva");
        Instant newStart = START.plus(Duration.ofDays(14));

        service.reschedule(principal(organizer), party.getPublicId(),
                new ReschedulePartyRequest(newStart, newStart.plus(Duration.ofHours(5))));

        assertThat(party.getStatus()).isEqualTo(PartyStatus.PUBLICADA);
        assertThat(party.getStartsAt()).isEqualTo(newStart);
        assertThat(party.getStatusReason()).isNull();
        verify(events).publishEvent(new DomainEvent.PartyRescheduled(1L, 10L));
    }

    @Test
    void rescheduleNeedsAPostponedPartyAndAFutureDate() {
        Party party = published();
        assertThatThrownBy(() -> service.reschedule(principal(organizer), party.getPublicId(),
                new ReschedulePartyRequest(START, END)))
                .isInstanceOf(ConflictException.class);

        party.postpone(null);
        Instant past = NOW.minus(Duration.ofDays(1));
        assertThatThrownBy(() -> service.reschedule(principal(organizer), party.getPublicId(),
                new ReschedulePartyRequest(past, past.plus(Duration.ofHours(4)))))
                .isInstanceOf(BadRequestException.class);
        assertThat(party.getStatus()).isEqualTo(PartyStatus.ADIADA);
    }

    @Test
    void changingTheDateOfAPublishedPartyWarnsTheAudience() {
        Party party = published();
        PartyUpdateRequest newDates = new PartyUpdateRequest(null, null, START.plus(Duration.ofDays(1)),
                END.plus(Duration.ofDays(1)), null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);

        service.update(principal(organizer), party.getPublicId(), newDates);

        verify(events).publishEvent(new DomainEvent.PartyRescheduled(1L, 10L));
    }

    // ---------------- festas recorrentes ----------------

    @Test
    void repeatCreatesDraftCopiesInTheSameSeries() {
        Party source = published();

        service.repeat(principal(organizer), source.getPublicId(),
                new RepeatPartyRequest(RepeatPartyRequest.Frequency.WEEKLY, 3, null));

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties, times(3)).save(saved.capture());
        List<Party> copies = saved.getAllValues();
        assertThat(source.getSeriesId()).isNotNull();
        assertThat(copies).allSatisfy(copy -> {
            assertThat(copy.getSeriesId()).isEqualTo(source.getSeriesId());
            assertThat(copy.getStatus()).isEqualTo(PartyStatus.RASCUNHO);
            assertThat(copy.getTitle()).isEqualTo(source.getTitle());
            assertThat(copy.getPriceType()).isEqualTo(source.getPriceType());
            assertThat(Duration.between(copy.getStartsAt(), copy.getEndsAt())).isEqualTo(Duration.ofHours(6));
        });
        assertThat(copies).extracting(Party::getStartsAt).containsExactly(
                START.plus(Duration.ofDays(7)), START.plus(Duration.ofDays(14)), START.plus(Duration.ofDays(21)));
        verify(events, never()).publishEvent(any());
    }

    @Test
    void repeatWithPublishAnnouncesTheSeriesOnlyOnce() {
        Party source = published();

        service.repeat(principal(organizer), source.getPublicId(),
                new RepeatPartyRequest(RepeatPartyRequest.Frequency.BIWEEKLY, 2, true));

        ArgumentCaptor<Party> saved = ArgumentCaptor.forClass(Party.class);
        verify(parties, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).allMatch(copy -> copy.getStatus() == PartyStatus.PUBLICADA);
        assertThat(saved.getAllValues().get(1).getStartsAt()).isEqualTo(START.plus(Duration.ofDays(28)));
        verify(events, times(1)).publishEvent(any(DomainEvent.PartyPublished.class));
    }

    /** Festa importada sem organizador reflete a agenda do provedor: repetir inventaria datas (409). */
    @Test
    void repeatRefusesAnImportedPartyWithoutOrganizer() {
        Party imported = Party.imported("ticketmaster", "tm-1");
        imported.assignIdForTesting(20);
        imported.setTitle("Show");
        imported.setStartsAt(START);
        imported.setEndsAt(END);
        imported.placeAt("Arena", null, "São Paulo", "sao paulo", com.findparty.api.util.GeoUtils.point(-23.55, -46.63));
        imported.setPrice(PriceType.UNKNOWN, null, null, "BRL");
        imported.publish();
        existing(imported);

        assertThatThrownBy(() -> service.repeat(principal(admin), imported.getPublicId(),
                new RepeatPartyRequest(RepeatPartyRequest.Frequency.WEEKLY, 2, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("reivindique");
        verify(parties, never()).save(any());
    }

    // ---------------- festas de um organizador ----------------

    /** Mesma regra do perfil: entre duas pessoas que se bloquearam, a lista de festas também dá 404. */
    @Test
    void organizerPartiesAreHiddenWhenThereIsABlockEitherWay() {
        User demoted = user(4, "exorg", Role.USER);
        User viewer = user(5, "ana", Role.USER);
        lenient().when(users.findActiveByUsername("exorg")).thenReturn(java.util.Optional.of(demoted));
        when(blocks.existsEitherWay(4L, 5L)).thenReturn(true);
        service = new PartyService(parties, genres, users, likes, favorites, attendances, ratings,
                new PartyLookup(parties, new OrganizerPolicy()), new OrganizerPolicy(),
                visibility(blocks, follows), currentUser(viewer), venueService, media, audit,
                mapper, events, props(), fixedClock());

        assertThatThrownBy(() -> service.byOrganizer("exorg", null, principal(viewer),
                org.springframework.data.domain.PageRequest.of(0, 20)))
                .isInstanceOf(NotFoundException.class);
    }

    // ---------------- moderação ----------------

    @Test
    void removalByModerationHidesThePartyFromThePublic() {
        Party party = published();

        assertThat(service.removeByModeration(party.getPublicId(), "evento falso", admin)).isTrue();

        assertThat(party.getStatus()).isEqualTo(PartyStatus.REMOVIDA);
        assertThat(party.getStatus().isPublic()).isFalse();
        verify(events).publishEvent(new DomainEvent.PartyRemoved(2L, 10L));
        assertThat(service.removeByModeration(party.getPublicId(), "de novo", admin)).isFalse();
    }
}
