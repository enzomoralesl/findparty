package com.findparty.api.mapper;

import java.util.List;
import java.util.Objects;

import com.findparty.api.dto.response.report.ReportResponse.ReportedContent;
import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.report.Report;
import com.findparty.api.model.user.User;
import com.findparty.api.service.media.MediaService;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ReportMapper {

    private final UserMapper userMapper;

    private final MediaService media;

    public ReportMapper(UserMapper userMapper, MediaService media) {
        this.userMapper = userMapper;
        this.media = media;
    }

    /** Visão de quem denunciou: sem dados de outros denunciantes. */
    public ReportResponse toOwnView(Report r) {
        return new ReportResponse(r.getId(), null, r.getTargetType(), r.getTargetPublicId(), r.getReason(),
                r.getDetails(), r.getStatus(), null, r.getCreatedAt(), r.getResolvedAt(), null, null);
    }

    public ReportResponse toAdminView(Report r, @Nullable Long openForTarget, @Nullable ReportedContent content) {
        return new ReportResponse(r.getId(), userMapper.toSummary(r.getReporter()), r.getTargetType(),
                r.getTargetPublicId(), r.getReason(), r.getDetails(), r.getStatus(), openForTarget,
                r.getCreatedAt(), r.getResolvedAt(), r.getResolutionNote(), content);
    }

    public ReportedContent toContent(Party p) {
        return new ReportedContent(author(p.getOrganizer()), p.getTitle(), urls(p.getImages()), p.getPublicId(),
                p.getTitle(), null, null, p.getStatus().isPublic());
    }

    public ReportedContent toContent(Comment c) {
        Party party = c.targetParty();
        return new ReportedContent(author(c.getAuthor()), c.getText(), List.of(), party.getPublicId(),
                party.getTitle(), c.getPost() == null ? null : c.getPost().getPublicId(), null, !c.isDeleted());
    }

    public ReportedContent toContent(Post p) {
        return new ReportedContent(author(p.getAuthor()), p.getText(), urls(p.getImageKeys()),
                p.getParty().getPublicId(), p.getParty().getTitle(), p.getPublicId(), null, !p.isDeleted());
    }

    public ReportedContent toContent(Rating r) {
        return new ReportedContent(author(r.getUser()), r.getText(), List.of(), r.getParty().getPublicId(),
                r.getParty().getTitle(), null, r.getScore(), true);
    }

    private @Nullable UserSummary author(@Nullable User user) {
        return user == null ? null : userMapper.toSummary(user);
    }

    private List<String> urls(List<String> keys) {
        return keys.stream().map(media::resolveUrl).filter(Objects::nonNull).toList();
    }
}
