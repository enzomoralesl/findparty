package com.findparty.api.mapper;

import java.util.Comparator;
import java.util.List;

import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.model.party.Genre;
import com.findparty.api.model.party.Party;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.GeoUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class PartyMapper {

    private final MediaService media;
    private final UserMapper userMapper;

    public PartyMapper(MediaService media, UserMapper userMapper) {
        this.media = media;
        this.userMapper = userMapper;
    }

    public PartySummaryResponse toSummary(Party p) {
        return toSummary(p, null);
    }

    public PartySummaryResponse toSummary(Party p, @Nullable Double distanceMeters) {
        String cover = p.getImages().isEmpty() ? null : media.resolveUrl(p.getImages().getFirst());
        Double distanceKm = distanceMeters == null ? null : Math.round(distanceMeters / 100.0) / 10.0;
        return new PartySummaryResponse(p.getPublicId(), p.getTitle(), p.getStartsAt(), p.getEndsAt(),
                p.getVenueName(), p.getCity(),
                GeoUtils.latitude(p.getLocation()), GeoUtils.longitude(p.getLocation()),
                cover, p.getPriceMin(), p.getPriceMax(), p.getCurrency(), p.isFree(), genres(p),
                p.getStatus(), p.getOrigin(), p.getLikeCount(), p.getFavoriteCount(), p.getGoingCount(),
                p.getRatingAverage(), p.getRatingCount(), distanceKm);
    }

    public PartyResponse toResponse(Party p, PartyResponse.@Nullable ViewerState viewer) {
        List<String> imageUrls = p.getImages().stream().map(media::resolveUrl).toList();
        return new PartyResponse(p.getPublicId(), p.getTitle(), p.getDescription(), p.getStartsAt(), p.getEndsAt(),
                p.getTimezone(),
                new PartyResponse.Venue(p.getVenueName(), p.getAddress(), p.getCity(),
                        GeoUtils.latitude(p.getLocation()), GeoUtils.longitude(p.getLocation())),
                p.getPriceMin(), p.getPriceMax(), p.getCurrency(), p.isFree(), p.getAgeRating(), p.getTicketUrl(),
                imageUrls, genres(p),
                p.getOrganizer() == null ? null : userMapper.toSummary(p.getOrganizer()),
                p.getStatus(), p.getCancelReason(), p.getOrigin(), p.getProvider(), p.getExternalUrl(),
                new PartyResponse.Stats(p.getLikeCount(), p.getFavoriteCount(), p.getGoingCount(),
                        p.getRatingAverage(), p.getRatingCount()),
                viewer, p.getCreatedAt(), p.getUpdatedAt());
    }

    public GenreResponse toGenre(Genre g) {
        return new GenreResponse(g.getSlug(), g.getName());
    }

    private List<GenreResponse> genres(Party p) {
        return p.getGenres().stream()
                .sorted(Comparator.comparing(Genre::getName))
                .map(this::toGenre)
                .toList();
    }
}
