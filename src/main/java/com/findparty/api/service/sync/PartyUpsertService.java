package com.findparty.api.service.sync;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.GenreMapping;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.repository.party.GenreMappingRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.venue.VenueService;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Point;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Upsert idempotente de festas importadas, chaveado por (provider, external_id) — há índice único no banco.
 * Festas com {@code sync_locked} (editadas manualmente) não são sobrescritas. Quando o provedor cancela,
 * adia, muda a data ou o local de uma festa já publicada, quem marcou "vou" ou favoritou é avisado; uma festa
 * nova num local cadastrado avisa quem segue o local.
 */
@Service
public class PartyUpsertService {

    private static final Logger log = LoggerFactory.getLogger(PartyUpsertService.class);
    static final String FALLBACK_GENRE = "outros";

    public enum Outcome { CREATED, UPDATED, LOCKED }

    private final PartyRepository parties;
    private final GenreMappingRepository genreMappings;
    private final GenreRepository genres;
    private final VenueService venueService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public PartyUpsertService(PartyRepository parties, GenreMappingRepository genreMappings, GenreRepository genres,
                              VenueService venueService, ApplicationEventPublisher events, Clock clock) {
        this.parties = parties;
        this.genreMappings = genreMappings;
        this.genres = genres;
        this.venueService = venueService;
        this.events = events;
        this.clock = clock;
    }

    /** De-para de gêneros do provedor (nome externo em minúsculas → gênero interno). */
    @Transactional(readOnly = true)
    public GenreResolver genreResolver(String provider) {
        Map<String, Long> map = new HashMap<>();
        for (GenreMapping m : genreMappings.findByProvider(provider)) {
            map.put(m.getExternalName().toLowerCase(), m.getGenre().getId());
        }
        Long fallback = genres.findBySlugIn(List.of(FALLBACK_GENRE)).stream().findFirst()
                .map(Genre::getId).orElse(null);
        return new GenreResolver(map, fallback);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome upsert(ExternalEvent e, GenreResolver resolver) {
        Instant now = clock.instant();
        Optional<Party> existing = parties.findByProviderAndExternalId(e.provider(), e.externalId());
        if (existing.isPresent() && existing.get().isSyncLocked()) {
            existing.get().markSynced(now, existing.get().getExternalUrl());
            return Outcome.LOCKED;
        }
        Party party = existing.orElseGet(() -> Party.imported(e.provider(), e.externalId()));
        if (existing.isEmpty()) {
            apply(party, e, resolver, now);
            parties.save(party);
            announceNew(party, now);
            return Outcome.CREATED;
        }
        Snapshot before = new Snapshot(party.getStatus(), party.getStartsAt(), party.getEndsAt(),
                party.getVenueName(), party.getLocation());
        apply(party, e, resolver, now);
        announceChanges(party, before);
        return Outcome.UPDATED;
    }

    /** Conta festas futuras do provedor, no raio da cidade, que não vieram nesta execução completa. */
    @Transactional
    public int markMissing(String provider, Instant runStartedAt, double lat, double lng, int radiusKm) {
        return parties.incrementMissedSyncs(provider, runStartedAt, lat, lng, radiusKm * 1000.0);
    }

    private void apply(Party p, ExternalEvent e, GenreResolver resolver, Instant now) {
        p.setTitle(e.title());
        p.setDescription(e.description());
        p.setStartsAt(e.startsAt());
        p.setEndsAt(e.endsAt());
        p.setTimezone(validZone(e.timezone()));
        if (e.venueExternalId() != null) {
            p.placeAt(venueService.upsertImported(e.provider(), e.venueExternalId(), e.venueName(), e.address(),
                    e.city(), e.latitude(), e.longitude()));
        } else {
            p.placeAt(e.venueName(), e.address(), e.city(), TextUtils.normalizeCity(e.city()),
                    GeoUtils.point(e.latitude(), e.longitude()));
        }
        p.setPrice(priceType(e.priceMin(), e.priceMax()), e.priceMin(), e.priceMax(),
                e.currency() == null ? "BRL" : e.currency());
        // o provedor só informa quando há exigência de maioridade; o resto fica "não informada", não "livre"
        p.setAgeRating(e.adultsOnly() ? AgeRating.DEZOITO : AgeRating.NAO_INFORMADA);
        p.setTicketUrl(e.ticketUrl());
        p.replaceImages(e.imageUrls());
        p.replaceGenres(resolveGenres(e.genreNames(), resolver));
        p.replaceLineup(e.lineup());
        p.refreshSearchText();

        switch (e.status()) {
            case CANCELLED -> {
                if (p.getStatus().isUpcoming()) {
                    p.cancel("Cancelada pelo provedor");
                }
            }
            case POSTPONED -> {
                if (p.getStatus() == PartyStatus.PUBLICADA) {
                    p.postpone("Adiada pelo provedor");
                }
            }
            case ACTIVE -> {
                if (p.getStatus() == PartyStatus.ADIADA) {
                    p.reschedule(e.startsAt(), e.endsAt());
                }
            }
        }
        if (p.getStatus() == PartyStatus.PUBLICADA && p.hasEnded(now)) {
            p.markEnded();
        }
        p.markSynced(now, e.ticketUrl());
    }

    /** Sem valores, o preço é desconhecido (não gratuito); valor máximo zero significa gratuito. */
    static PriceType priceType(@Nullable BigDecimal min, @Nullable BigDecimal max) {
        if (min == null && max == null) {
            return PriceType.UNKNOWN;
        }
        BigDecimal highest = max != null ? max : min;
        return highest.signum() == 0 ? PriceType.FREE : PriceType.PAID;
    }

    /**
     * Festa nova num local cadastrado: quem segue o local é avisado (NEW_PARTY_AT_VENUE, sem autor). Só vale
     * para festa publicada que ainda não terminou. O feed ignora eventos do sistema (ActivityRecorder).
     */
    private void announceNew(Party party, Instant now) {
        if (party.getVenue() != null && party.getStatus() == PartyStatus.PUBLICADA && !party.hasEnded(now)) {
            events.publishEvent(new DomainEvent.PartyPublished(DomainEvent.SYSTEM, party.getId()));
        }
    }

    /**
     * Mesmas regras da edição manual (PartyService): mudar a data, ou reativar uma festa adiada, é remarcação
     * ({@code PARTY_RESCHEDULED}, que também libera um novo lembrete); mudar só o local é {@code PARTY_CHANGED}.
     */
    private void announceChanges(Party party, Snapshot before) {
        PartyStatus status = party.getStatus();
        Long id = party.getId();
        boolean dateChanged = !before.startsAt().equals(party.getStartsAt()) || !before.endsAt().equals(party.getEndsAt());
        boolean placeChanged = !before.venueName().equals(party.getVenueName())
                || !before.location().equalsExact(party.getLocation());
        if (status == PartyStatus.CANCELADA && before.status() != PartyStatus.CANCELADA) {
            events.publishEvent(new DomainEvent.PartyCancelled(DomainEvent.SYSTEM, id));
        } else if (status == PartyStatus.ADIADA && before.status() == PartyStatus.PUBLICADA) {
            events.publishEvent(new DomainEvent.PartyPostponed(DomainEvent.SYSTEM, id));
        } else if (status == PartyStatus.PUBLICADA && (before.status() == PartyStatus.ADIADA || dateChanged)) {
            events.publishEvent(new DomainEvent.PartyRescheduled(DomainEvent.SYSTEM, id));
        } else if (status == PartyStatus.PUBLICADA && placeChanged) {
            events.publishEvent(new DomainEvent.PartyScheduleChanged(DomainEvent.SYSTEM, id, "Local alterado pelo provedor"));
        }
    }

    /** Estado da festa antes de aplicar o evento, para decidir quem avisar. */
    private record Snapshot(PartyStatus status, Instant startsAt, Instant endsAt, String venueName, Point location) {
    }

    private Set<Genre> resolveGenres(List<String> names, GenreResolver resolver) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String n : names) {
            Long id = resolver.byExternalName().get(n.toLowerCase());
            if (id != null) {
                ids.add(id);
            } else {
                log.debug("Gênero externo sem mapeamento: {}", n);
            }
        }
        if (ids.isEmpty() && resolver.fallbackGenreId() != null) {
            ids.add(resolver.fallbackGenreId());
        }
        Set<Genre> result = new LinkedHashSet<>();
        ids.stream().limit(5).forEach(id -> result.add(genres.getReferenceById(id)));
        return result;
    }

    private static String validZone(@Nullable String zone) {
        try {
            return ZoneId.of(String.valueOf(zone)).getId();
        } catch (RuntimeException ex) {
            return "America/Sao_Paulo";
        }
    }

    public record GenreResolver(Map<String, Long> byExternalName, @Nullable Long fallbackGenreId) {
    }
}
