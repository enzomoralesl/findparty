package com.findparty.api.mapper;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartyClaimResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyClaim;
import com.findparty.api.model.user.AccountState;
import com.findparty.api.model.user.User;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.GeoUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class PartyMapper {

    private final MediaService media;
    private final UserMapper userMapper;
    private final AppProperties props;

    public PartyMapper(MediaService media, UserMapper userMapper, AppProperties props) {
        this.media = media;
        this.userMapper = userMapper;
        this.props = props;
    }

    public PartySummaryResponse toSummary(Party p) {
        return toSummary(p, null);
    }

    public PartySummaryResponse toSummary(Party p, @Nullable Double distanceMeters) {
        String cover = p.getImages().isEmpty() ? null : media.resolveUrl(p.getImages().getFirst());
        Double distanceKm = distanceMeters == null ? null : Math.round(distanceMeters / 100.0) / 10.0;
        return new PartySummaryResponse(p.getPublicId(), p.getTitle(), p.getStartsAt(), p.getEndsAt(),
                p.getTimezone(), p.getVenueName(), p.getCity(),
                GeoUtils.latitude(p.getLocation()), GeoUtils.longitude(p.getLocation()),
                cover, p.getPriceType(), p.getPriceMin(), p.getPriceMax(), p.getCurrency(), p.isFree(), genres(p),
                p.getStatus(), p.getOrigin(), p.getLikeCount(), p.getFavoriteCount(), p.getGoingCount(),
                p.getRatingAverage(), p.getRatingCount(), distanceKm);
    }

    /** Para quem gere a festa: mostra o organizador, a menos que a conta dele esteja banida. */
    public PartyResponse toResponse(Party p, PartyResponse.@Nullable ViewerState viewer) {
        User organizer = p.getOrganizer();
        return toResponse(p, viewer, organizer != null && organizer.accountState() != AccountState.BANIDA);
    }

    /**
     * {@code showOrganizer}: o perfil do organizador existe para quem está vendo (decidido pela
     * ContentVisibilityPolicy: conta banida e bloqueio).
     */
    public PartyResponse toResponse(Party p, PartyResponse.@Nullable ViewerState viewer, boolean showOrganizer) {
        List<String> imageUrls = p.getImages().stream().map(media::resolveUrl).filter(Objects::nonNull).toList();
        return new PartyResponse(p.getPublicId(), p.getTitle(), p.getDescription(), p.getStartsAt(), p.getEndsAt(),
                p.getTimezone(),
                new PartyResponse.Venue(p.getVenue() == null ? null : p.getVenue().getPublicId(),
                        p.getVenueName(), p.getAddress(), p.getCity(),
                        GeoUtils.latitude(p.getLocation()), GeoUtils.longitude(p.getLocation())),
                p.getPriceType(), p.getPriceMin(), p.getPriceMax(), p.getCurrency(), p.isFree(), p.getAgeRating(),
                p.getTicketUrl(), imageUrls, genres(p), List.copyOf(p.getLineup()),
                showOrganizer && p.getOrganizer() != null ? userMapper.toSummary(p.getOrganizer()) : null,
                p.getStatus(), p.getStatusReason(), p.getOrigin(), p.getProvider(), p.getExternalUrl(),
                isStale(p), p.getSeriesId(),
                new PartyResponse.Stats(p.getLikeCount(), p.getFavoriteCount(), p.getGoingCount(),
                        p.getRatingAverage(), p.getRatingCount()),
                viewer, p.getCreatedAt(), p.getUpdatedAt());
    }

    public PartyClaimResponse toClaim(PartyClaim c) {
        return new PartyClaimResponse(c.getId(), c.getParty().getPublicId(), c.getParty().getTitle(),
                userMapper.toSummary(c.getUser()), c.getMessage(), c.getStatus(), c.getDecisionNote(),
                c.getCreatedAt(), c.getDecidedAt());
    }

    public GenreResponse toGenre(Genre g) {
        return new GenreResponse(g.getSlug(), g.getName());
    }

    /** Festa importada que o provedor deixou de listar por várias execuções completas seguidas. */
    private boolean isStale(Party p) {
        return p.isImported() && p.getMissedSyncs() >= props.sync().staleAfterMissedRuns();
    }

    private List<GenreResponse> genres(Party p) {
        return p.getGenres().stream()
                .sorted(Comparator.comparing(Genre::getName))
                .map(this::toGenre)
                .toList();
    }
}
