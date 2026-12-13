package com.findparty.api.service.party;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.party.PartySearchParams;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.party.PartySearchCriteria;
import com.findparty.api.repository.party.PartySearchCriteria.BoundingBox;
import com.findparty.api.repository.party.PartySearchCriteria.SortKey;
import com.findparty.api.repository.party.PartySearchCriteria.ZoneWindow;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.repository.venue.VenueRepository;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Busca com filtros + listagens especiais (hoje, fim de semana, em alta). Só festas PUBLICADA. */
@Service
@Transactional(readOnly = true)
public class PartySearchService {

    static final double DEFAULT_RADIUS_KM = 25;

    private final PartyRepository parties;
    private final GenreRepository genres;
    private final UserRepository users;
    private final VenueRepository venues;
    private final PartyMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public PartySearchService(PartyRepository parties, GenreRepository genres, UserRepository users,
                              VenueRepository venues, PartyMapper mapper, AppProperties props, Clock clock) {
        this.parties = parties;
        this.genres = genres;
        this.users = users;
        this.venues = venues;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    public PageResponse<PartySummaryResponse> search(PartySearchParams p, Pageable pageable) {
        Instant from = p.from() != null ? p.from() : clock.instant();
        if (p.to() != null && p.to().isBefore(from)) {
            throw new BadRequestException("invalid-range", "'to' deve ser depois de 'from'");
        }
        return run(p, from, p.to(), List.of(), parseSort(p.sort()), false, pageable);
    }

    /** Festas de hoje, com "hoje" calculado no fuso de cada festa. */
    public PageResponse<PartySummaryResponse> today(PartySearchParams p, Pageable pageable) {
        requireLocation(p);
        return inZoneWindows(p, DateRanges::today, pageable);
    }

    /** Sexta 18h a domingo 23h59, no fuso de cada festa. */
    public PageResponse<PartySummaryResponse> thisWeekend(PartySearchParams p, Pageable pageable) {
        requireLocation(p);
        return inZoneWindows(p, DateRanges::thisWeekend, pageable);
    }

    public PageResponse<PartySummaryResponse> trending(PartySearchParams p, Pageable pageable) {
        return run(p, clock.instant(), null, List.of(), SortKey.TRENDING, true, pageable);
    }

    /** Festas em alta na cidade; se não houver nenhuma, as em alta de qualquer lugar. Usado pelo feed. */
    public List<PartySummaryResponse> trendingNear(String city, int limit) {
        Pageable page = PageRequest.of(0, limit);
        PartySearchParams inCity = new PartySearchParams(city, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        List<PartySummaryResponse> found = trending(inCity, page).content();
        if (!found.isEmpty() || city.isBlank()) {
            return found;
        }
        PartySearchParams anywhere = new PartySearchParams(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        return trending(anywhere, page).content();
    }

    public List<GenreResponse> genres() {
        return genres.findAllByOrderByNameAsc().stream().map(mapper::toGenre).toList();
    }

    private PageResponse<PartySummaryResponse> inZoneWindows(PartySearchParams p,
                                                             BiFunction<Instant, ZoneId, DateRanges.Range> range,
                                                             Pageable pageable) {
        Instant now = clock.instant();
        List<ZoneWindow> windows = new ArrayList<>();
        for (String timezone : parties.findPublishedTimezones()) {
            try {
                DateRanges.Range r = range.apply(now, ZoneId.of(timezone));
                windows.add(new ZoneWindow(timezone, r.from(), r.to()));
            } catch (DateTimeException e) {
                // fuso inválido gravado em alguma festa: ela fica fora das listagens por data local
            }
        }
        if (windows.isEmpty()) {
            return PageResponse.of(Page.<PartySummaryResponse>empty(pageable));
        }
        return run(p, null, null, windows, p.sort() == null ? SortKey.DATE : parseSort(p.sort()), false, pageable);
    }

    private PageResponse<PartySummaryResponse> run(PartySearchParams p, @Nullable Instant from, @Nullable Instant to,
                                                   List<ZoneWindow> zoneWindows, SortKey sort, boolean trendingOnly,
                                                   Pageable pageable) {
        if ((p.lat() == null) != (p.lng() == null)) {
            throw new BadRequestException("invalid-coordinates", "Envie lat e lng juntos");
        }
        boolean hasPoint = p.lat() != null && p.lng() != null;
        if (sort == SortKey.DISTANCE && !hasPoint) {
            throw new BadRequestException("distance-needs-point", "Ordenar por distância exige lat e lng");
        }
        Double radiusMeters = hasPoint ? (p.radiusKm() != null ? p.radiusKm() : DEFAULT_RADIUS_KM) * 1000 : null;
        Long organizerId = p.organizer() == null || p.organizer().isBlank() ? null
                : users.findActiveByUsername(p.organizer().strip())
                .orElseThrow(() -> new NotFoundException("Organizador")).getId();
        Long venueId = p.venueId() == null ? null
                : venues.findByPublicId(p.venueId()).orElseThrow(() -> new NotFoundException("Local")).getId();
        String text = TextUtils.blankToNull(p.q());

        PartySearchCriteria criteria = new PartySearchCriteria(
                p.city() == null || p.city().isBlank() ? null : TextUtils.normalizeCity(p.city()),
                from, to, zoneWindows,
                p.lat(), p.lng(), radiusMeters,
                boundingBox(p),
                p.genres() == null ? List.of() : p.genres(),
                p.priceMax(),
                Boolean.TRUE.equals(p.free()),
                p.ageRating(),
                text == null ? null : TextUtils.normalize(text),
                organizerId, venueId,
                trendingOnly,
                sort,
                props.rating().priorMean(), props.rating().priorWeight());
        var result = parties.search(criteria, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.of(result, hit -> mapper.toSummary(hit.party(), hit.distanceMeters()));
    }

    /** Área visível do mapa: os quatro cantos vêm juntos, com mínimo menor que máximo. */
    private static @Nullable BoundingBox boundingBox(PartySearchParams p) {
        if (!p.hasBox()) {
            return null;
        }
        if (p.minLat() == null || p.minLng() == null || p.maxLat() == null || p.maxLng() == null) {
            throw new BadRequestException("invalid-box", "Envie minLat, minLng, maxLat e maxLng juntos");
        }
        if (p.minLat() >= p.maxLat() || p.minLng() >= p.maxLng()) {
            throw new BadRequestException("invalid-box", "minLat/minLng devem ser menores que maxLat/maxLng");
        }
        return new BoundingBox(p.minLat(), p.minLng(), p.maxLat(), p.maxLng());
    }

    private static void requireLocation(PartySearchParams p) {
        boolean hasCity = p.city() != null && !p.city().isBlank();
        boolean hasPoint = p.lat() != null && p.lng() != null;
        if (!hasCity && !hasPoint && !p.hasBox()) {
            throw new BadRequestException("location-required", "Informe 'city', 'lat'/'lng' ou a área do mapa");
        }
    }

    static SortKey parseSort(@Nullable String sort) {
        if (sort == null) {
            return SortKey.DATE;
        }
        return switch (sort) {
            case "date" -> SortKey.DATE;
            case "popularity" -> SortKey.POPULARITY;
            case "rating" -> SortKey.RATING;
            case "distance" -> SortKey.DISTANCE;
            default -> throw new BadRequestException("invalid-sort", "sort aceita: date, popularity, rating, distance");
        };
    }
}
