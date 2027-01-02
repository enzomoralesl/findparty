package com.findparty.api.service.party;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.party.CancelPartyRequest;
import com.findparty.api.dto.request.party.PartyCreateRequest;
import com.findparty.api.dto.request.party.PartyUpdateRequest;
import com.findparty.api.dto.request.party.PostponePartyRequest;
import com.findparty.api.dto.request.party.RepeatPartyRequest;
import com.findparty.api.dto.request.party.ReschedulePartyRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.interaction.PartyLikeRepository;
import com.findparty.api.repository.party.GenreRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.venue.VenueService;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Point;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD e ciclo de vida das festas:
 * RASCUNHO → PUBLICADA → (ADIADA → PUBLICADA) → CANCELADA | ENCERRADA; SUSPENSA enquanto o organizador está
 * banido; REMOVIDA pela moderação. Quem pode gerir a festa é decidido pela {@link OrganizerPolicy}.
 */
@Service
public class PartyService {

    static final Duration MAX_DURATION = Duration.ofHours(72);
    static final String AUDIT_TARGET = "PARTY";
    private static final Set<PartyStatus> SERIES_VISIBLE = EnumSet.of(PartyStatus.PUBLICADA, PartyStatus.ADIADA,
            PartyStatus.ENCERRADA, PartyStatus.CANCELADA);

    private final PartyRepository parties;
    private final GenreRepository genres;
    private final UserRepository users;
    private final PartyLikeRepository likes;
    private final FavoriteRepository favorites;
    private final AttendanceRepository attendances;
    private final RatingRepository ratings;
    private final PartyLookup lookup;
    private final OrganizerPolicy organizers;
    private final ContentVisibilityPolicy visibility;
    private final CurrentUserService currentUser;
    private final VenueService venueService;
    private final MediaService media;
    private final AuditService audit;
    private final PartyMapper mapper;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public PartyService(PartyRepository parties, GenreRepository genres, UserRepository users,
                        PartyLikeRepository likes, FavoriteRepository favorites, AttendanceRepository attendances,
                        RatingRepository ratings, PartyLookup lookup, OrganizerPolicy organizers,
                        ContentVisibilityPolicy visibility,
                        CurrentUserService currentUser, VenueService venueService,
                        MediaService media, AuditService audit, PartyMapper mapper, ApplicationEventPublisher events,
                        AppProperties props, Clock clock) {
        this.parties = parties;
        this.genres = genres;
        this.users = users;
        this.likes = likes;
        this.favorites = favorites;
        this.attendances = attendances;
        this.ratings = ratings;
        this.lookup = lookup;
        this.organizers = organizers;
        this.visibility = visibility;
        this.currentUser = currentUser;
        this.venueService = venueService;
        this.media = media;
        this.audit = audit;
        this.mapper = mapper;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public PartyResponse create(AuthenticatedUser principal, PartyCreateRequest req) {
        User me = currentUser.require(principal);
        if (!organizers.hasOrganizerRole(me)) {
            throw new ForbiddenActionException("Só organizadores podem criar festas");
        }
        validateDates(req.startsAt(), req.endsAt(), clock.instant(), me.isAdmin());
        if (req.ageRating() == AgeRating.NAO_INFORMADA) {
            throw new BadRequestException("age-rating-required", "Informe a classificação etária da festa");
        }

        Party party = Party.manual(me);
        party.setTitle(req.title().strip());
        party.setDescription(TextUtils.blankToNull(req.description()));
        party.setStartsAt(req.startsAt());
        party.setEndsAt(req.endsAt());
        party.setTimezone(validZone(req.timezone()));
        if (req.venueId() != null) {
            if (req.venueName() != null || req.city() != null || req.latitude() != null || req.longitude() != null) {
                throw venueConflict();
            }
            party.placeAt(venueService.requireEntity(req.venueId()));
        } else {
            if (req.venueName() == null || req.city() == null || req.latitude() == null || req.longitude() == null) {
                throw new BadRequestException("venue-required",
                        "Informe venueId ou venueName, city, latitude e longitude");
            }
            party.placeAt(req.venueName().strip(), TextUtils.blankToNull(req.address()), req.city().strip(),
                    TextUtils.normalizeCity(req.city()), GeoUtils.point(req.latitude(), req.longitude()));
        }
        applyPricing(party, req.pricing(), req.priceMin(), req.priceMax(), req.currency() == null ? "BRL" : req.currency());
        party.setAgeRating(req.ageRating());
        party.setTicketUrl(TextUtils.blankToNull(req.ticketUrl()));
        party.replaceGenres(resolveGenres(req.genres()));
        List<String> images = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.PARTY_IMAGE, images);
        party.replaceImages(images);
        party.replaceLineup(cleanLineup(req.lineup()));
        party.refreshSearchText();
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
    public PartyResponse update(AuthenticatedUser principal, UUID partyId, PartyUpdateRequest req) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
        PartyStatus status = party.getStatus();
        boolean closed = status == PartyStatus.ENCERRADA || status == PartyStatus.CANCELADA
                || status == PartyStatus.REMOVIDA || status == PartyStatus.SUSPENSA;
        if (closed && !me.isAdmin()) {
            throw new ConflictException("party-closed",
                    "Festas encerradas, canceladas, suspensas ou removidas não podem ser editadas");
        }
        if (status == PartyStatus.ADIADA && (req.startsAt() != null || req.endsAt() != null)) {
            throw new ConflictException("party-postponed",
                    "A festa está adiada: remarque-a para dar a nova data");
        }
        Instant oldStart = party.getStartsAt();
        Instant oldEnd = party.getEndsAt();
        Point oldLocation = party.getLocation();
        String oldVenueName = party.getVenueName();

        if (req.title() != null) party.setTitle(req.title().strip());
        if (req.description() != null) party.setDescription(TextUtils.blankToNull(req.description()));
        if (req.startsAt() != null || req.endsAt() != null) {
            Instant startsAt = req.startsAt() != null ? req.startsAt() : oldStart;
            Instant endsAt = req.endsAt() != null ? req.endsAt() : oldEnd;
            // início inalterado pode estar no passado (ex.: estender o término de uma festa em andamento)
            validateDates(startsAt, endsAt, clock.instant(), me.isAdmin() || startsAt.equals(oldStart));
            party.setStartsAt(startsAt);
            party.setEndsAt(endsAt);
        }
        if (req.timezone() != null) party.setTimezone(validZone(req.timezone()));
        updatePlace(party, req);
        if (req.pricing() != null || req.priceMin() != null || req.priceMax() != null || req.currency() != null) {
            PriceType type = req.pricing() != null ? req.pricing()
                    : (req.priceMin() != null || req.priceMax() != null) ? PriceType.PAID : party.getPriceType();
            BigDecimal min = req.priceMin();
            BigDecimal max = req.priceMax();
            // pricing PAID com valor descreve o preço inteiro (o valor que falta é apagado); só um valor, sem
            // pricing, muda esse valor e mantém o outro
            boolean replacesBoth = req.pricing() == PriceType.PAID && (min != null || max != null);
            if (type == PriceType.PAID && !replacesBoth) {
                min = min != null ? min : party.getPriceMin();
                max = max != null ? max : party.getPriceMax();
            }
            applyPricing(party, type, min, max, req.currency() != null ? req.currency() : party.getCurrency());
        }
        if (req.ageRating() != null) {
            if (req.ageRating() == AgeRating.NAO_INFORMADA && !party.isImported()) {
                throw new BadRequestException("age-rating-required", "Informe a classificação etária da festa");
            }
            party.setAgeRating(req.ageRating());
        }
        if (req.ticketUrl() != null) party.setTicketUrl(TextUtils.blankToNull(req.ticketUrl()));
        if (req.genres() != null) party.replaceGenres(resolveGenres(req.genres()));
        if (req.imageKeys() != null) {
            List<String> newKeys = req.imageKeys().stream()
                    .filter(k -> !party.getImages().contains(k))
                    .toList();
            media.requireOwnedKeys(me, UploadPurpose.PARTY_IMAGE, newKeys);
            party.replaceImages(req.imageKeys());
        }
        if (req.lineup() != null) party.replaceLineup(cleanLineup(req.lineup()));
        party.refreshSearchText();
        if (party.isImported()) {
            // edição manual de uma festa importada: a sincronização deixa de sobrescrevê-la
            party.lockSync();
        }
        if (!party.isOwnedBy(me.getId())) {
            audit.record(me, ModerationActionType.PARTY_EDITED, AUDIT_TARGET, party.getPublicId(), null);
        }

        boolean dateChanged = !oldStart.equals(party.getStartsAt()) || !oldEnd.equals(party.getEndsAt());
        boolean placeChanged = !oldVenueName.equals(party.getVenueName())
                || !oldLocation.equalsExact(party.getLocation());
        if (party.getStatus() == PartyStatus.PUBLICADA) {
            // mudar a data equivale a remarcar: quem ia é avisado na hora e o lembrete volta a valer para a nova data
            if (dateChanged) {
                events.publishEvent(new DomainEvent.PartyRescheduled(me.getId(), party.getId()));
            } else if (placeChanged) {
                events.publishEvent(new DomainEvent.PartyScheduleChanged(me.getId(), party.getId(), "Local alterado"));
            }
        }
        return mapper.toResponse(party, viewerState(party, me));
    }

    @Transactional
    public PartyResponse publish(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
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

    /** Cancela uma festa publicada, adiada ou suspensa. Quem marcou "vou" ou favoritou é avisado. */
    @Transactional
    public PartyResponse cancel(AuthenticatedUser principal, UUID partyId, CancelPartyRequest req) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
        if (!party.getStatus().isUpcoming() && party.getStatus() != PartyStatus.SUSPENSA) {
            throw new ConflictException("invalid-transition",
                    party.getStatus() == PartyStatus.RASCUNHO
                            ? "Rascunhos não são cancelados; exclua o rascunho"
                            : "Só festas publicadas, adiadas ou suspensas podem ser canceladas");
        }
        party.cancel(TextUtils.blankToNull(req.reason()));
        if (!party.isOwnedBy(me.getId())) {
            audit.record(me, ModerationActionType.PARTY_CANCELLED, AUDIT_TARGET, party.getPublicId(), req.reason());
        }
        events.publishEvent(new DomainEvent.PartyCancelled(me.getId(), party.getId()));
        return mapper.toResponse(party, viewerState(party, me));
    }

    /** Adia sem nova data: a festa sai das buscas, mantém as presenças e avisa quem ia. */
    @Transactional
    public PartyResponse postpone(AuthenticatedUser principal, UUID partyId, PostponePartyRequest req) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
        if (party.getStatus() != PartyStatus.PUBLICADA || party.hasEnded(clock.instant())) {
            throw new ConflictException("invalid-transition", "Só festas publicadas que ainda não terminaram podem ser adiadas");
        }
        party.postpone(TextUtils.blankToNull(req.reason()));
        events.publishEvent(new DomainEvent.PartyPostponed(me.getId(), party.getId()));
        return mapper.toResponse(party, viewerState(party, me));
    }

    /** Dá a nova data a uma festa adiada; ela volta a ficar publicada. */
    @Transactional
    public PartyResponse reschedule(AuthenticatedUser principal, UUID partyId, ReschedulePartyRequest req) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
        if (party.getStatus() != PartyStatus.ADIADA) {
            throw new ConflictException("invalid-transition", "Só festas adiadas são remarcadas; para mudar a data use a edição");
        }
        validateDates(req.startsAt(), req.endsAt(), clock.instant(), false);
        party.reschedule(req.startsAt(), req.endsAt());
        events.publishEvent(new DomainEvent.PartyRescheduled(me.getId(), party.getId()));
        return mapper.toResponse(party, viewerState(party, me));
    }

    /** Só rascunhos podem ser excluídos (não têm interações). Festas publicadas são canceladas. */
    @Transactional
    public void deleteDraft(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, party);
        if (party.getStatus() != PartyStatus.RASCUNHO) {
            throw new ConflictException("not-a-draft", "Só rascunhos podem ser excluídos; use o cancelamento");
        }
        parties.delete(party);
    }

    /**
     * Repete a festa nas próximas datas (semanal, quinzenal ou mensal), no mesmo horário local. As cópias
     * entram na mesma série da original. Com {@code publish} e a original publicada, as cópias já nascem
     * publicadas; o feed recebe uma única entrada, da primeira data.
     *
     * <p>As cópias são festas MANUAIS do mesmo organizador. Uma festa importada sem organizador não é repetida
     * (409 {@code not-repeatable}): ela reflete a agenda do provedor, e as cópias inventariam datas que ele não
     * anunciou; depois de reivindicada, pode ser repetida. Como festa manual precisa de classificação etária, uma
     * original importada com NAO_INFORMADA gera cópias com DEZOITO (a opção mais restritiva).
     */
    @Transactional
    public List<PartySummaryResponse> repeat(AuthenticatedUser principal, UUID partyId, RepeatPartyRequest req) {
        User me = currentUser.require(principal);
        Party source = lookup.requireAny(partyId);
        organizers.requireCanManageParty(me, source);
        User organizer = source.getOrganizer();
        if (organizer == null) {
            throw new ConflictException("not-repeatable",
                    "Festas importadas sem organizador não podem ser repetidas; reivindique a festa antes");
        }
        if (source.getStatus() != PartyStatus.RASCUNHO && source.getStatus() != PartyStatus.PUBLICADA) {
            throw new ConflictException("invalid-transition", "Só rascunhos e festas publicadas podem ser repetidos");
        }
        if (source.getSeriesId() == null) {
            source.setSeriesId(UUID.randomUUID());
        }
        boolean publish = Boolean.TRUE.equals(req.publish()) && source.getStatus() == PartyStatus.PUBLICADA;
        ZoneId zone = ZoneId.of(source.getTimezone());
        ZonedDateTime start = source.getStartsAt().atZone(zone);
        ZonedDateTime end = source.getEndsAt().atZone(zone);

        List<Party> copies = new ArrayList<>();
        for (int i = 1; i <= req.occurrences(); i++) {
            Party copy = Party.manual(organizer);
            copy.setTitle(source.getTitle());
            copy.setDescription(source.getDescription());
            copy.setStartsAt(shift(start, req.frequency(), i).toInstant());
            copy.setEndsAt(shift(end, req.frequency(), i).toInstant());
            copy.setTimezone(source.getTimezone());
            if (source.getVenue() != null) {
                copy.placeAt(source.getVenue());
            } else {
                copy.placeAt(source.getVenueName(), source.getAddress(), source.getCity(),
                        source.getCityNormalized(), source.getLocation());
            }
            copy.setPrice(source.getPriceType(), source.getPriceMin(), source.getPriceMax(), source.getCurrency());
            copy.setAgeRating(source.getAgeRating() == AgeRating.NAO_INFORMADA ? AgeRating.DEZOITO : source.getAgeRating());
            copy.setTicketUrl(source.getTicketUrl());
            copy.replaceGenres(new LinkedHashSet<>(source.getGenres()));
            copy.replaceImages(List.copyOf(source.getImages()));
            copy.replaceLineup(List.copyOf(source.getLineup()));
            copy.setSeriesId(source.getSeriesId());
            copy.refreshSearchText();
            if (publish) {
                copy.publish();
            }
            copies.add(parties.save(copy));
        }
        if (publish) {
            events.publishEvent(new DomainEvent.PartyPublished(me.getId(), copies.getFirst().getId()));
        }
        return copies.stream().map(mapper::toSummary).toList();
    }

    /** Demais datas da mesma série (inclui a própria festa). Festa sem série devolve só ela. */
    @Transactional(readOnly = true)
    public List<PartySummaryResponse> series(UUID partyId, @Nullable AuthenticatedUser viewer) {
        Party party = lookup.requireVisible(partyId, currentUser.optional(viewer).orElse(null));
        if (party.getSeriesId() == null) {
            return List.of(mapper.toSummary(party));
        }
        return parties.findBySeries(party.getSeriesId(), SERIES_VISIBLE).stream().map(mapper::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public PartyResponse get(UUID partyId, @Nullable AuthenticatedUser viewerPrincipal) {
        User viewer = currentUser.optional(viewerPrincipal).orElse(null);
        Party party = lookup.requireVisible(partyId, viewer);
        // a festa é pública, mas o organizador só aparece para quem enxerga o perfil dele (banimento e bloqueio)
        boolean showOrganizer = party.getOrganizer() != null
                && visibility.isProfileVisibleTo(party.getOrganizer(), viewer);
        return mapper.toResponse(party, viewer == null ? null : viewerState(party, viewer), showOrganizer);
    }

    /** Festas que organizo, em qualquer status, inclusive rascunhos. */
    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> mine(AuthenticatedUser principal, Pageable pageable) {
        User me = currentUser.require(principal);
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "startsAt"));
        return PageResponse.of(parties.findByOrganizerId(me.getId(), sorted), p -> mapper.toSummary(p));
    }

    /** Festas públicas de um organizador. {@code when}: upcoming (padrão) ou past. */
    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> byOrganizer(String username, @Nullable String when,
                                                          @Nullable AuthenticatedUser viewerPrincipal, Pageable pageable) {
        User viewer = currentUser.optional(viewerPrincipal).orElse(null);
        // mesma regra do perfil: conta banida, excluída ou com bloqueio em qualquer sentido → 404
        User organizer = users.findActiveByUsername(username)
                .filter(u -> visibility.isProfileVisibleTo(u, viewer))
                .orElseThrow(() -> new NotFoundException("Usuário"));
        Instant now = clock.instant();
        Page<Party> page = switch (when == null ? "upcoming" : when) {
            case "upcoming" -> parties.findUpcomingByOrganizer(organizer.getId(), now, pageable);
            case "past" -> parties.findPastByOrganizer(organizer.getId(), now, pageable);
            default -> throw new BadRequestException("invalid-filter", "when aceita: upcoming, past");
        };
        return PageResponse.of(page, p -> mapper.toSummary(p));
    }

    /**
     * Retira a festa do ar por decisão da moderação (uso interno do ReportService). Diferente do
     * cancelamento, a festa deixa de ser visível para o público. Retorna false se ela já estava removida.
     */
    @Transactional
    public boolean removeByModeration(UUID partyId, @Nullable String reason, User admin) {
        Party party = lookup.requireAny(partyId);
        if (party.getStatus() == PartyStatus.REMOVIDA) {
            return false;
        }
        party.removeByModeration(TextUtils.blankToNull(reason));
        events.publishEvent(new DomainEvent.PartyRemoved(admin.getId(), party.getId()));
        return true;
    }

    private PartyResponse.ViewerState viewerState(Party party, User viewer) {
        Long uid = viewer.getId();
        Long pid = party.getId();
        Instant now = clock.instant();
        AttendanceStatus attendance = attendances.findByUserIdAndPartyId(uid, pid).map(Attendance::getStatus).orElse(null);
        Rating rating = ratings.findByUserIdAndPartyId(uid, pid).orElse(null);
        boolean attended = attendance == AttendanceStatus.ATTENDED;
        return new PartyResponse.ViewerState(
                likes.existsByUserIdAndPartyId(uid, pid),
                favorites.existsByUserIdAndPartyId(uid, pid),
                attendance,
                rating == null ? null : rating.getScore(),
                rating == null ? null : rating.getText(),
                organizers.canManageParty(viewer, party),
                !attended && party.acceptsGoing(now),
                !attended && party.isWithinWindowAfterEnd(now, props.attendance().attendedWindow()),
                attended && !party.isOwnedBy(uid) && party.isWithinWindowAfterEnd(now, props.rating().window()));
    }

    private void updatePlace(Party party, PartyUpdateRequest req) {
        boolean inline = req.venueName() != null || req.address() != null || req.city() != null
                || req.latitude() != null || req.longitude() != null;
        if (req.venueId() != null) {
            if (inline) {
                throw venueConflict();
            }
            party.placeAt(venueService.requireEntity(req.venueId()));
            return;
        }
        if (!inline) {
            return;
        }
        if ((req.latitude() == null) != (req.longitude() == null)) {
            throw new BadRequestException("invalid-coordinates", "Envie latitude e longitude juntas");
        }
        String city = req.city() != null ? req.city().strip() : party.getCity();
        Point location = req.latitude() != null && req.longitude() != null
                ? GeoUtils.point(req.latitude(), req.longitude()) : party.getLocation();
        party.placeAt(req.venueName() != null ? req.venueName().strip() : party.getVenueName(),
                req.address() != null ? TextUtils.blankToNull(req.address()) : party.getAddress(),
                city, TextUtils.normalizeCity(city), location);
    }

    /** PAID exige valor maior que zero; FREE e UNKNOWN não aceitam valores. */
    private static void applyPricing(Party party, PriceType type, @Nullable BigDecimal min, @Nullable BigDecimal max,
                                     String currency) {
        if (type == PriceType.PAID) {
            if (min == null && max == null) {
                throw new BadRequestException("price-required", "Festa paga precisa de priceMin e/ou priceMax");
            }
            if (min != null && max != null && min.compareTo(max) > 0) {
                throw new BadRequestException("invalid-price", "Preço mínimo maior que o máximo");
            }
            BigDecimal highest = max != null ? max : min;
            if (highest.signum() == 0) {
                throw new BadRequestException("invalid-price", "Festa paga precisa de valor maior que zero; para gratuita use pricing FREE");
            }
        } else if (min != null || max != null) {
            throw new BadRequestException("price-not-allowed", "priceMin e priceMax só valem com pricing PAID");
        }
        party.setPrice(type, min, max, currency);
    }

    private static ZonedDateTime shift(ZonedDateTime base, RepeatPartyRequest.Frequency frequency, int times) {
        return switch (frequency) {
            case WEEKLY -> base.plusWeeks(times);
            case BIWEEKLY -> base.plusWeeks(2L * times);
            case MONTHLY -> base.plusMonths(times);
        };
    }

    private static List<String> cleanLineup(@Nullable List<String> lineup) {
        if (lineup == null) {
            return List.of();
        }
        return lineup.stream().map(String::strip).filter(s -> !s.isEmpty()).distinct().toList();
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
            throw new BadRequestException("invalid-genre", "Gênero inexistente");
        }
        return new LinkedHashSet<>(found);
    }

    private static BadRequestException venueConflict() {
        return new BadRequestException("venue-conflict",
                "Informe venueId ou os dados do local (venueName, city, latitude, longitude), não os dois");
    }
}
