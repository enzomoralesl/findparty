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
        return new RatingResponse(r.getId(), userMapper.toSummary(r.getUser()), r.getParty().getPublicId(),
                r.getParty().getTitle(), r.getScore(), r.getText(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
