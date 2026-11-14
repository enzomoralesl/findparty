package com.findparty.api.mapper;

import java.util.Objects;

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

    public PostResponse toResponse(Post p) {
        return new PostResponse(p.getPublicId(), userMapper.toSummary(p.getAuthor()), p.getParty().getPublicId(),
                p.getParty().getTitle(), p.getText(),
                p.getImageKeys().stream().map(media::resolveUrl).filter(Objects::nonNull).toList(),
                p.getCommentCount(), p.getCreatedAt(), p.getEditedAt());
    }
}
