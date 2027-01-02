package com.findparty.api.mapper;

import com.findparty.api.dto.response.venue.VenueResponse;
import com.findparty.api.model.venue.Venue;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.GeoUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class VenueMapper {

    private final MediaService media;

    public VenueMapper(MediaService media) {
        this.media = media;
    }

    public VenueResponse toResponse(Venue v, @Nullable Boolean followedByMe, @Nullable Boolean canEdit) {
        return new VenueResponse(v.getPublicId(), v.getName(), v.getAddress(), v.getCity(),
                GeoUtils.latitude(v.getLocation()), GeoUtils.longitude(v.getLocation()),
                v.getDescription(), media.resolveUrl(v.getImageKey()), v.getFollowerCount(), followedByMe, canEdit);
    }
}
