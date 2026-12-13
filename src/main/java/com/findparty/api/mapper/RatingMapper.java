package com.findparty.api.mapper;

import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.model.rating.Rating;
import org.springframework.stereotype.Component;

@Component
public class RatingMapper {

    private final UserMapper userMapper;

    public RatingMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public RatingResponse toResponse(Rating r) {
        return toResponse(r, false);
    }

    /** {@code hiddenByBlock}: quem está vendo bloqueou o autor (ver ContentVisibilityPolicy). */
    public RatingResponse toResponse(Rating r, boolean hiddenByBlock) {
        RatingResponse.OrganizerReply reply = r.getReplyText() == null || r.getRepliedAt() == null ? null
                : new RatingResponse.OrganizerReply(r.getReplyText(), r.getRepliedAt(), r.isReplyOutdated());
        return new RatingResponse(r.getPublicId(), userMapper.toSummary(r.getUser()), r.getParty().getPublicId(),
                r.getParty().getTitle(), r.getScore(), r.getText(), reply, hiddenByBlock, r.getCreatedAt(),
                r.getUpdatedAt());
    }
}
