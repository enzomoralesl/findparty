package com.findparty.api.mapper;

import com.findparty.api.dto.response.feed.ActivityResponse;
import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.model.feed.Activity;
import org.springframework.stereotype.Component;

@Component
public class ActivityMapper {

    private final UserMapper userMapper;
    private final PartyMapper partyMapper;

    public ActivityMapper(UserMapper userMapper, PartyMapper partyMapper) {
        this.userMapper = userMapper;
        this.partyMapper = partyMapper;
    }

    public ActivityResponse toResponse(Activity a) {
        return new ActivityResponse(a.getType(), userMapper.toSummary(a.getActor(), FollowStatus.FOLLOWING),
                partyMapper.toSummary(a.getParty()), a.getCreatedAt());
    }
}
