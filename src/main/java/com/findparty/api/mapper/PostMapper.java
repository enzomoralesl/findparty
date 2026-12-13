package com.findparty.api.mapper;

import java.util.List;
import java.util.Objects;

import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.model.post.Post;
import com.findparty.api.service.media.MediaService;
import org.springframework.stereotype.Component;

@Component
public class PostMapper {

    private final UserMapper userMapper;
    private final MediaService media;

    public PostMapper(UserMapper userMapper, MediaService media) {
        this.userMapper = userMapper;
        this.media = media;
    }

    public PostResponse toResponse(Post p, List<MentionResponse> mentions) {
        return toResponse(p, false, mentions);
    }

    /** {@code hiddenByBlock}: quem está vendo bloqueou o autor (ver ContentVisibilityPolicy). */
    public PostResponse toResponse(Post p, boolean hiddenByBlock, List<MentionResponse> mentions) {
        return new PostResponse(p.getPublicId(), userMapper.toSummary(p.getAuthor()), p.getParty().getPublicId(),
                p.getParty().getTitle(), p.getText(), mentions,
                p.getImageKeys().stream().map(media::resolveUrl).filter(Objects::nonNull).toList(),
                p.getCommentCount(), hiddenByBlock, p.getCreatedAt(), p.getEditedAt());
    }
}
