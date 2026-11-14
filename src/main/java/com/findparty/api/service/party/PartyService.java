package com.findparty.api.service.party;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.party.CancelPartyRequest;
import com.findparty.api.dto.request.party.PartyCreateRequest;
import com.findparty.api.dto.request.party.PartyUpdateRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.interaction.PartyLikeRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.ResourceAuthorization;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRUD e ciclo de vida das festas (RASCUNHO → PUBLICADA → CANCELADA | ENCERRADA). */
@Service
public class PartyService {

    static final Duration MAX_DURATION = Duration.ofHours(72);

    private final PartyRepository parties;
    private final GenreRepository genres;
    private final UserRepository users;
    private final PartyLikeRepository likes;
    private final FavoriteRepository favorites;
    private final AttendanceRepository attendances;
    private final RatingRepository ratings;
    private final PartyLookup lookup;
    private final ResourceAuthorization authz;
    private final MediaService media;
    private final PartyMapper mapper;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public PartyService(PartyRepository parties, GenreRepository genres, UserRepository users,
                        PartyLikeRepository likes, FavoriteRepository favorites, AttendanceRepository attendances,
                        RatingRepository ratings, PartyLookup lookup, ResourceAuthorization authz,
                        MediaService media, PartyMapper mapper, ApplicationEventPublisher events,
                        AppProperties props, Clock clock) {
        this.parties = parties;
        this.genres = genres;
        this.users = users;
        this.likes = likes;
        this.favorites = favorites;
        this.attendances = attendances;
        this.ratings = ratings;
        this.lookup = lookup;
        this.authz = authz;
        this.media = media;
        this.mapper = mapper;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public PartyResponse create(User me, PartyCreateRequest req) {
        if (me.getRole() != Role.ORGANIZER && me.getRole() != Role.ADMIN) {
            throw new ForbiddenActionException("Só organizadores podem criar festas");
        }
        Instant now = clock.instant();
        validateDates(req.startsAt(), req.endsAt(), now, me.isAdmin());
        validatePrice(req.priceMin(), req.priceMax());

        Party party = Party.manual(users.getReferenceById(me.getId()));
        party.setTitle(req.title().strip());
        party.setDescription(TextUtils.blankToNull(req.description()));
        party.setStartsAt(req.startsAt());
        party.setEndsAt(req.endsAt());
        party.setTimezone(validZone(req.timezone()));
        party.setVenueName(req.venueName().strip());
        party.setAddress(TextUtils.blankToNull(req.address()));
        party.setCity(req.city().strip(), TextUtils.normalizeCity(req.city()));
        party.setLocation(GeoUtils.point(req.latitude(), req.longitude()));
        party.setPrice(req.priceMin(), req.priceMax(), req.currency() == null ? "BRL" : req.currency());
        party.setAgeRating(req.ageRating());
        party.setTicketUrl(TextUtils.blankToNull(req.ticketUrl()));
        party.replaceGenres(resolveGenres(req.genres()));
        List<String> images = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.PARTY_IMAGE, images);
        party.replaceImages(images);
        if (Boolean.TRUE.equals(req.publish())) {
            party.publish();
        }
        Party saved = parties.save(party);
        if (saved.getStatus() == PartyStatus.PUBLICADA) {
            events.publishEvent(new DomainEvent.PartyPublished(me.getId(), saved.getId()));
        }
        return mapper.toResponse(saved, viewerState(saved, me));
    }

    @Transactional
    public PartyResponse update(User me, UUID partyId, PartyUpdateRequest req) {
        Party party = lookup.requireAny(partyId);
        authz.requireCanEditParty(me, party);
        if ((party.getStatus() == PartyStatus.ENCERRADA || party.getStatus() == PartyStatus.CANCELADA) && !me.isAdmin()) {
            throw new ConflictException("party-closed", "Festas encerradas ou canceladas não podem ser editadas");
        }
        Instant oldStart = party.getStartsAt();
        Instant oldEnd = party.getEndsAt();
        String oldVenue = party.getVenueName();

        if (req.title() != null) party.setTitle(req.title().strip());
        if (req.description() != null) party.setDescription(TextUtils.blankToNull(req.description()));
        Instant startsAt = req.startsAt() != null ? req.startsAt() : party.getStartsAt();
        Instant endsAt = req.endsAt() != null ? req.endsAt() : party.getEndsAt();
        if (req.startsAt() != null || req.endsAt() != null) {
            // início inalterado pode estar no passado (ex.: estender o término de uma festa em andamento)
            validateDates(startsAt, endsAt, clock.instant(), me.isAdmin() || startsAt.equals(oldStart));
            party.setStartsAt(startsAt);
            party.setEndsAt(endsAt);
        }
        if (req.timezone() != null) party.setTimezone(validZone(req.timezone()));
        if (req.venueName() != null) party.setVenueName(req.venueName().strip());
        if (req.address() != null) party.setAddress(TextUtils.blankToNull(req.address()));
        if (req.city() != null) party.setCity(req.city().strip(), TextUtils.normalizeCity(req.city()));
        if ((req.latitude() == null) != (req.longitude() == null)) {
            throw new BadRequestException("invalid-coordinates", "Envie latitude e longitude juntas");
        }
        if (req.latitude() != null && req.longitude() != null) {
            party.setLocation(GeoUtils.point(req.latitude(), req.longitude()));
        }
        if (req.priceMin() != null || req.priceMax() != null || req.currency() != null) {
            BigDecimal min = req.priceMin() != null ? req.priceMin() : party.getPriceMin();
            BigDecimal max = req.priceMax() != null ? req.priceMax() : party.getPriceMax();
            validatePrice(min, max);
            party.setPrice(min, max, req.currency() != null ? req.currency() : party.getCurrency());
        }
        if (req.ageRating() != null) party.setAgeRating(req.ageRating());
        if (req.ticketUrl() != null) party.setTicketUrl(TextUtils.blankToNull(req.ticketUrl()));
        if (req.genres() != null) party.replaceGenres(resolveGenres(req.genres()));
        if (req.imageKeys() != null) {
            List<String> newKeys = req.imageKeys().stream()
                    .filter(k -> !party.getImages().contains(k))
                    .toList();
            media.requireOwnedKeys(me, UploadPurpose.PARTY_IMAGE, newKeys);
            party.replaceImages(req.imageKeys());
        }
        if (party.isImported()) {
            // edição manual de ADMIN: o sync não deve sobrescrever
            party.lockSync();
        }

        boolean scheduleChanged = !oldStart.equals(party.getStartsAt()) || !oldEnd.equals(party.getEndsAt())
                || !Objects.equals(oldVenue, party.getVenueName());
        if (scheduleChanged && party.getStatus() == PartyStatus.PUBLICADA) {
            events.publishEvent(new DomainEvent.PartyScheduleChanged(me.getId(), party.getId(),
                    "Data ou local alterados"));
        }
        return mapper.toResponse(party, viewerState(party, me));
    }

    @Transactional
    public PartyResponse publish(User me, UUID partyId) {
        Party party = lookup.requireAny(partyId);
        authz.requireCanEditParty(me, party);
        if (party.getStatus() != PartyStatus.RASCUNHO) {
            throw new ConflictException("invalid-transition", "Só rascunhos podem ser publicados");
        }
        if (party.hasEnded(clock.instant())) {
            throw new BusinessRuleException("party-in-past", "Não é possível publicar uma festa que já terminou");
        }
        party.publish();
        events.publishEvent(new DomainEvent.PartyPublished(me.getId(), party.getId()));
        return mapper.toResponse(party, viewerState(party, me));
    }

    @Transactional
    public PartyResponse cancel(User me, UUID partyId, CancelPartyRequest req) {
        Party party = lookup.requireAny(partyId);
        authz.requireCanEditParty(me, party);
        if (party.getStatus() != PartyStatus.PUBLICADA) {
            throw new ConflictException("invalid-transition",
                    party.getStatus() == PartyStatus.RASCUNHO
                            ? "Rascunhos não são cancelados; exclua o rascunho"
                            : "Só festas publicadas podem ser canceladas");
        }
        party.cancel(TextUtils.blankToNull(req.reason()));
        return mapper.toResponse(party, viewerState(party, me));
    }

    /** Só rascunhos podem ser excluídos (não têm interações). Festas publicadas são canceladas. */
    @Transactional
    public void deleteDraft(User me, UUID partyId) {
        Party party = lookup.requireAny(partyId);
        authz.requireCanEditParty(me, party);
        if (party.getStatus() != PartyStatus.RASCUNHO) {
            throw new ConflictException("not-a-draft", "Só rascunhos podem ser excluídos; use o cancelamento");
        }
        parties.delete(party);
    }

    @Transactional(readOnly = true)
    public PartyResponse get(UUID partyId, @Nullable User viewer) {
        Party party = lookup.requireVisible(partyId, viewer);
        return mapper.toResponse(party, viewer == null ? null : viewerState(party, viewer));
    }

    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> mine(User me, Pageable pageable) {
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "startsAt"));
        return PageResponse.of(parties.findByOrganizerId(me.getId(), sorted), p -> mapper.toSummary(p));
    }

    private PartyResponse.ViewerState viewerState(Party party, User viewer) {
        Long uid = viewer.getId();
        Long pid = party.getId();
        return new PartyResponse.ViewerState(
                likes.existsByUserIdAndPartyId(uid, pid),
                favorites.existsByUserIdAndPartyId(uid, pid),
                attendances.findByUserIdAndPartyId(uid, pid).map(Attendance::getStatus).orElse(null),
                ratings.findByUserIdAndPartyId(uid, pid).map(Rating::getScore).orElse(null),
                authz.canEditParty(viewer, party));
    }

    private void validateDates(Instant startsAt, Instant endsAt, Instant now, boolean allowPast) {
        if (!endsAt.isAfter(startsAt)) {
            throw new BadRequestException("invalid-dates", "O término deve ser depois do início");
        }
        if (Duration.between(startsAt, endsAt).compareTo(MAX_DURATION) > 0) {
            throw new BadRequestException("invalid-dates", "A festa pode durar no máximo 72 horas");
        }
        if (!allowPast && !startsAt.isAfter(now)) {
            throw new BadRequestException("invalid-dates", "O início precisa estar no futuro");
        }
    }

    private static void validatePrice(@Nullable BigDecimal min, @Nullable BigDecimal max) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BadRequestException("invalid-price", "Preço mínimo maior que o máximo");
        }
    }

    private String validZone(@Nullable String zone) {
        if (zone == null || zone.isBlank()) {
            return props.defaultTimezone().getId();
        }
        try {
            return ZoneId.of(zone).getId();
        } catch (DateTimeException e) {
            throw new BadRequestException("invalid-timezone", "Fuso horário inválido: " + zone);
        }
    }

    private Set<Genre> resolveGenres(List<String> slugs) {
        Set<String> wanted = new HashSet<>(slugs);
        List<Genre> found = genres.findBySlugIn(wanted);
        if (found.size() != wanted.size()) {
            throw new BadRequestException("invalid-genre", "Gênero inexistente; consulte GET /genres");
        }
        return new LinkedHashSet<>(found);
    }
}
