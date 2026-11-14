package com.findparty.api.mapper;

import java.util.List;

import com.findparty.api.dto.response.comment.CommentResponse;
import com.findparty.api.model.comment.Comment;
import org.springframework.stereotype.Component;

@Component
public class CommentMapper {

    public static final String REMOVED_TEXT = "[removido]";

    private final UserMapper userMapper;

    public CommentMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public CommentResponse toResponse(Comment c) {
        return toResponse(c, List.of());
    }

    public CommentResponse toResponse(Comment c, List<CommentResponse> replies) {
        boolean deleted = c.isDeleted();
        return new CommentResponse(c.getPublicId(),
                deleted ? null : userMapper.toSummary(c.getAuthor()),
                deleted ? REMOVED_TEXT : c.getText(),
                deleted,
                c.getParent() == null ? null : c.getParent().getPublicId(),
                c.getReplyCount(),
                replies,
                c.getCreatedAt(),
                deleted ? null : c.getEditedAt());
    }
}
