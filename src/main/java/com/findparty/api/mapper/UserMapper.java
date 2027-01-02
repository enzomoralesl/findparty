package com.findparty.api.mapper;

import com.findparty.api.dto.response.user.AdminUserResponse;
import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.dto.response.user.OrganizerRequestResponse;
import com.findparty.api.dto.response.user.PublicProfileResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.user.OrganizerRequest;
import com.findparty.api.model.user.User;
import com.findparty.api.service.media.MediaService;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

    private final MediaService media;

    public UserMapper(MediaService media) {
        this.media = media;
    }

    public UserProfileResponse toProfile(User u) {
        return new UserProfileResponse(u.getPublicId(), u.getName(), u.getUsername(), u.getEmail(),
                u.isEmailVerified(), u.getCity(), media.resolveUrl(u.getPhotoKey()), u.getBio(), u.getBirthDate(),
                u.getRole(), u.getAttendanceVisibility(), u.isPrivateAccount(), u.getCreatedAt());
    }

    public UserSummary toSummary(User u) {
        return toSummary(u, null);
    }

    public UserSummary toSummary(User u, @Nullable FollowStatus followStatus) {
        return new UserSummary(u.getPublicId(), u.getUsername(), u.getName(), media.resolveUrl(u.getPhotoKey()),
                u.isPrivateAccount(), followStatus == null ? null : followStatus == FollowStatus.FOLLOWING, followStatus);
    }

    public PublicProfileResponse toPublicProfile(User u, PublicProfileResponse.Counters counters,
                                                 @Nullable FollowStatus followStatus,
                                                 @Nullable Boolean followsMe) {
        return PublicProfileResponse.withRole(u.getPublicId(), u.getName(), u.getUsername(), u.getCity(),
                media.resolveUrl(u.getPhotoKey()), u.getBio(), u.getRole(), u.isPrivateAccount(), u.getCreatedAt(),
                counters, followStatus, followsMe);
    }

    public AdminUserResponse toAdmin(User u) {
        return new AdminUserResponse(u.getId(), u.getPublicId(), u.getUsername(), u.getName(), u.getEmail(),
                u.getRole(), u.isEnabled(), u.getCreatedAt());
    }

    public OrganizerRequestResponse toOrganizerRequest(OrganizerRequest r) {
        return new OrganizerRequestResponse(r.getId(), toSummary(r.getUser()), r.getMessage(), r.getStatus(),
                r.getDecisionNote(), r.getCreatedAt(), r.getDecidedAt());
    }
}
