package com.findparty.api.service.party;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.party.PartySearchParams;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.party.PartySearchCriteria;
import com.findparty.api.repository.party.PartySearchCriteria.SortKey;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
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
    private final PartyMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public PartySearchService(PartyRepository parties, GenreRepository genres, PartyMapper mapper,
                              AppProperties props, Clock clock) {
        this.parties = parties;
        this.genres = genres;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    public PageResponse<PartySummaryResponse> search(PartySearchParams p, Pageable pageable) {
        Instant now = clock.instant();
        Instant from = p.from() != null ? p.from() : now;
        if (p.to() != null && p.to().isBefore(from)) {
            throw new BadRequestException("invalid-range", "'to' deve ser depois de 'from'");
        }
        SortKey sort = parseSort(p.sort());
        return run(p, from, p.to(), sort, false, pageable);
    }

    public PageResponse<PartySummaryResponse> today(PartySearchParams p, Pageable pageable) {
        requireLocation(p);
        DateRanges.Range r = DateRanges.today(clock.instant(), props.defaultTimezone());
        return run(p, r.from(), r.to(), sortOr(p, SortKey.DATE), false, pageable);
    }

    public PageResponse<PartySummaryResponse> thisWeekend(PartySearchParams p, Pageable pageable) {
        requireLocation(p);
        DateRanges.Range r = DateRanges.thisWeekend(clock.instant(), props.defaultTimezone());
        return run(p, r.from(), r.to(), sortOr(p, SortKey.DATE), false, pageable);
    }

    public PageResponse<PartySummaryResponse> trending(PartySearchParams p, Pageable pageable) {
        return run(p, clock.instant(), null, SortKey.TRENDING, true, pageable);
    }

    public List<GenreResponse> genres() {
        return genres.findAllByOrderByNameAsc().stream().map(mapper::toGenre).toList();
    }

    private PageResponse<PartySummaryResponse> run(PartySearchParams p, Instant from, @Nullable Instant to,
                                                   SortKey sort, boolean trendingOnly, Pageable pageable) {
        boolean hasPoint = p.lat() != null && p.lng() != null;
        if ((p.lat() == null) != (p.lng() == null)) {
            throw new BadRequestException("invalid-coordinates", "Envie lat e lng juntos");
        }
        if (sort == SortKey.DISTANCE && !hasPoint) {
            throw new BadRequestException("distance-needs-point", "Ordenar por distância exige lat e lng");
        }
        Double radiusMeters = hasPoint ? (p.radiusKm() != null ? p.radiusKm() : DEFAULT_RADIUS_KM) * 1000 : null;
        PartySearchCriteria criteria = new PartySearchCriteria(
                p.city() == null || p.city().isBlank() ? null : TextUtils.normalizeCity(p.city()),
                from, to,
                p.lat(), p.lng(), radiusMeters,
                p.genres() == null ? List.of() : p.genres(),
                p.priceMax(),
                Boolean.TRUE.equals(p.free()),
                p.ageRating(),
                TextUtils.blankToNull(p.q()),
                PartyStatus.PUBLICADA,
                trendingOnly,
                sort);
        // a ordenação vem de 'sort' (whitelist); o sort do Pageable é ignorado
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        var result = parties.search(criteria, page);
        return PageResponse.of(result, hit -> mapper.toSummary(hit.party(), hit.distanceMeters()));
    }

    private static void requireLocation(PartySearchParams p) {
        if ((p.city() == null || p.city().isBlank()) && (p.lat() == null || p.lng() == null)) {
            throw new BadRequestException("location-required", "Informe 'city' ou 'lat'/'lng'");
        }
    }

    private static SortKey sortOr(PartySearchParams p, SortKey fallback) {
        return p.sort() == null ? fallback : parseSort(p.sort());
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
