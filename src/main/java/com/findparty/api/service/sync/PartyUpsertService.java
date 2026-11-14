package com.findparty.api.service.sync;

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
import com.findparty.api.repository.party.GenreMappingRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Upsert idempotente de festas importadas, chaveado por (provider, external_id) — há índice único no banco.
 * Festas com {@code sync_locked} (editadas por ADMIN) não são sobrescritas.
 */
@Service
public class PartyUpsertService {

    private static final Logger log = LoggerFactory.getLogger(PartyUpsertService.class);
    static final String FALLBACK_GENRE = "outros";

    public enum Outcome { CREATED, UPDATED, LOCKED }

    private final PartyRepository parties;
    private final GenreMappingRepository genreMappings;
    private final GenreRepository genres;
    private final Clock clock;

    public PartyUpsertService(PartyRepository parties, GenreMappingRepository genreMappings, GenreRepository genres,
                              Clock clock) {
        this.parties = parties;
        this.genreMappings = genreMappings;
        this.genres = genres;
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
        apply(party, e, resolver, now);
        if (existing.isEmpty()) {
            parties.save(party);
            return Outcome.CREATED;
        }
        return Outcome.UPDATED;
    }

    /** Conta festas futuras do provedor, no raio da cidade, que não vieram nesta execução. */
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
        p.setVenueName(e.venueName());
        p.setAddress(e.address());
        p.setCity(e.city(), TextUtils.normalizeCity(e.city()));
        p.setLocation(GeoUtils.point(e.latitude(), e.longitude()));
        p.setPrice(e.priceMin(), e.priceMax(), e.currency() == null ? "BRL" : e.currency());
        p.setAgeRating(e.adultsOnly() ? AgeRating.DEZOITO : AgeRating.LIVRE);
        p.setTicketUrl(e.ticketUrl());
        p.replaceImages(e.imageUrls());
        p.replaceGenres(resolveGenres(e.genreNames(), resolver));

        if (e.cancelled() && p.getStatus() == PartyStatus.PUBLICADA) {
            p.cancel("Cancelada pelo provedor");
        }
        if (p.getStatus() == PartyStatus.PUBLICADA && p.hasEnded(now)) {
            p.markEnded();
        }
        p.markSynced(now, e.ticketUrl());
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

    private static String validZone(String zone) {
        try {
            return ZoneId.of(zone).getId();
        } catch (RuntimeException ex) {
            return "America/Sao_Paulo";
        }
    }

    public record GenreResolver(Map<String, Long> byExternalName, Long fallbackGenreId) {
    }
}
