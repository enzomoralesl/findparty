package com.findparty.api.service.venue;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.venue.VenueRequest;
import com.findparty.api.dto.request.venue.VenueUpdateRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.dto.response.venue.VenueResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.mapper.VenueMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.model.venue.Venue;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.venue.VenueFollowRepository;
import com.findparty.api.repository.venue.VenueRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Point;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locais de festa (casas noturnas, espaços). Organizadores cadastram; a importação cria os que vêm do
 * provedor. Usuários seguem um local para serem avisados das festas anunciadas nele.
 */
@Service
public class VenueService {

    /** Festas futuras atualizadas quando o endereço do local muda. */
    static final int MAX_PARTIES_TO_REPLACE = 500;

    private final VenueRepository venues;
    private final VenueFollowRepository venueFollows;
    private final PartyRepository parties;
    private final CurrentUserService currentUser;
    private final OrganizerPolicy organizers;
    private final MediaService media;
    private final VenueMapper mapper;
    private final PartyMapper partyMapper;
    private final Clock clock;

    public VenueService(VenueRepository venues, VenueFollowRepository venueFollows, PartyRepository parties,
                        CurrentUserService currentUser, OrganizerPolicy organizers, MediaService media,
                        VenueMapper mapper, PartyMapper partyMapper, Clock clock) {
        this.venues = venues;
        this.venueFollows = venueFollows;
        this.parties = parties;
        this.currentUser = currentUser;
        this.organizers = organizers;
        this.media = media;
        this.mapper = mapper;
        this.partyMapper = partyMapper;
        this.clock = clock;
    }

    @Transactional
    public VenueResponse create(AuthenticatedUser principal, VenueRequest req) {
        User me = currentUser.require(principal);
        if (!organizers.hasOrganizerRole(me)) {
            throw new ForbiddenActionException("Só organizadores podem cadastrar locais");
        }
        Venue venue = Venue.createdBy(me);
        venue.place(req.name().strip(), TextUtils.blankToNull(req.address()), req.city().strip(),
                TextUtils.normalizeCity(req.city()), GeoUtils.point(req.latitude(), req.longitude()));
        venue.setDescription(TextUtils.blankToNull(req.description()));
        String imageKey = TextUtils.blankToNull(req.imageKey());
        if (imageKey != null) {
            media.requireOwnedKeys(me, UploadPurpose.VENUE_IMAGE, List.of(imageKey));
        }
        venue.setImageKey(imageKey);
        return mapper.toResponse(venues.save(venue), false, true);
    }

    /** Quem cadastrou o local e ainda é ORGANIZER, ou ADMIN (OrganizerPolicy). Locais importados só por ADMIN. */
    @Transactional
    public VenueResponse update(AuthenticatedUser principal, UUID venueId, VenueUpdateRequest req) {
        User me = currentUser.require(principal);
        Venue venue = requireEntity(venueId);
        organizers.requireCanManageVenue(me, venue);
        if ((req.latitude() == null) != (req.longitude() == null)) {
            throw new BadRequestException("invalid-coordinates", "Envie latitude e longitude juntas");
        }
        boolean placeChanged = req.name() != null || req.address() != null || req.city() != null || req.latitude() != null;
        if (placeChanged) {
            String city = req.city() != null ? req.city().strip() : venue.getCity();
            Point location = req.latitude() != null && req.longitude() != null
                    ? GeoUtils.point(req.latitude(), req.longitude()) : venue.getLocation();
            venue.place(req.name() != null ? req.name().strip() : venue.getName(),
                    req.address() != null ? TextUtils.blankToNull(req.address()) : venue.getAddress(),
                    city, TextUtils.normalizeCity(city), location);
            // as festas guardam uma cópia do endereço (usada nas buscas): atualiza as que ainda vão acontecer
            for (Party party : parties.findUpcomingByVenue(venue.getId(), clock.instant(),
                    PageRequest.of(0, MAX_PARTIES_TO_REPLACE))) {
                party.placeAt(venue);
                party.refreshSearchText();
            }
        }
        if (req.description() != null) {
            venue.setDescription(TextUtils.blankToNull(req.description()));
        }
        if (req.imageKey() != null) {
            String imageKey = TextUtils.blankToNull(req.imageKey());
            if (imageKey != null && !imageKey.equals(venue.getImageKey())) {
                media.requireOwnedKeys(me, UploadPurpose.VENUE_IMAGE, List.of(imageKey));
            }
            venue.setImageKey(imageKey);
        }
        return mapper.toResponse(venue, venueFollows.existsByUserIdAndVenueId(me.getId(), venue.getId()), true);
    }

    @Transactional(readOnly = true)
    public VenueResponse get(UUID venueId, @Nullable AuthenticatedUser viewer) {
        Venue venue = requireEntity(venueId);
        return currentUser.optional(viewer)
                .map(me -> mapper.toResponse(venue, venueFollows.existsByUserIdAndVenueId(me.getId(), venue.getId()),
                        organizers.canManageVenue(me, venue)))
                .orElseGet(() -> mapper.toResponse(venue, null, null));
    }

    /** Busca por nome e/ou cidade; os mais seguidos primeiro. */
    @Transactional(readOnly = true)
    public PageResponse<VenueResponse> search(@Nullable String q, @Nullable String city, Pageable pageable) {
        String name = q == null ? "" : TextUtils.escapeLike(q.strip().toLowerCase(Locale.ROOT));
        String cityNormalized = city == null || city.isBlank() ? "" : TextUtils.normalizeCity(city);
        return PageResponse.of(venues.search(cityNormalized, name, pageable), v -> mapper.toResponse(v, null, null));
    }

    /** {@code when}: upcoming (padrão) ou past. */
    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> parties(UUID venueId, @Nullable String when, Pageable pageable) {
        Venue venue = requireEntity(venueId);
        Instant now = clock.instant();
        Page<Party> page = switch (when == null ? "upcoming" : when) {
            case "upcoming" -> parties.findUpcomingByVenue(venue.getId(), now, pageable);
            case "past" -> parties.findPastByVenue(venue.getId(), now, pageable);
            default -> throw new BadRequestException("invalid-filter", "when aceita: upcoming, past");
        };
        return PageResponse.of(page, p -> partyMapper.toSummary(p));
    }

    @Transactional
    public void follow(AuthenticatedUser principal, UUID venueId) {
        User me = currentUser.require(principal);
        Venue venue = requireEntity(venueId);
        if (venueFollows.insertIfAbsent(me.getId(), venue.getId()) == 1) {
            venues.incrementFollowers(venue.getId(), 1);
        }
    }

    @Transactional
    public void unfollow(AuthenticatedUser principal, UUID venueId) {
        User me = currentUser.require(principal);
        Venue venue = requireEntity(venueId);
        if (venueFollows.deleteByPair(me.getId(), venue.getId()) == 1) {
            venues.incrementFollowers(venue.getId(), -1);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<VenueResponse> followed(AuthenticatedUser principal, Pageable pageable) {
        User me = currentUser.require(principal);
        return PageResponse.of(venueFollows.findFollowedBy(me.getId(), pageable), 
                v -> mapper.toResponse(v, true, organizers.canManageVenue(me, v)));
    }

    /** Uso interno de outros services. */
    @Transactional(readOnly = true)
    public Venue requireEntity(UUID venueId) {
        return venues.findByPublicId(venueId).orElseThrow(() -> new NotFoundException("Local"));
    }

    /** Usado pela importação: o local do provedor é criado na primeira vez e atualizado nas seguintes. */
    @Transactional
    public Venue upsertImported(String provider, String externalId, String name, @Nullable String address,
                                String city, double latitude, double longitude) {
        Venue venue = venues.findByProviderAndExternalId(provider, externalId)
                .orElseGet(() -> Venue.imported(provider, externalId));
        venue.place(name, address, city, TextUtils.normalizeCity(city), GeoUtils.point(latitude, longitude));
        return venue.isNew() ? venues.save(venue) : venue;
    }
}
