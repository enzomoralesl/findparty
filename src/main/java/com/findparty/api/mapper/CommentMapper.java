package com.findparty.api.mapper;

import java.util.List;

import com.findparty.api.dto.response.comment.CommentResponse;
import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.model.comment.Comment;
import org.springframework.stereotype.Component;

@Component
public class CommentMapper {

    public static final String REMOVED_TEXT = "[removido]";

    private final UserMapper userMapper;

    public CommentMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /** Comentário recém-criado ou editado pelo próprio autor: sem respostas e sem marca de bloqueio. */
    public CommentResponse toResponse(Comment c, List<MentionResponse> mentions) {
        return toResponse(c, List.of(), false, mentions);
    }

    /** {@code hiddenByBlock}: quem está vendo bloqueou o autor (ver ContentVisibilityPolicy). */
    public CommentResponse toResponse(Comment c, List<CommentResponse> replies, boolean hiddenByBlock,
                                      List<MentionResponse> mentions) {
        boolean deleted = c.isDeleted();
        return new CommentResponse(c.getPublicId(),
                c.targetParty().getPublicId(),
                c.getPost() == null ? null : c.getPost().getPublicId(),
                deleted ? null : userMapper.toSummary(c.getAuthor()),
                deleted ? REMOVED_TEXT : c.getText(),
                deleted ? List.of() : mentions,
                deleted,
                !deleted && hiddenByBlock,
                c.getParent() == null ? null : c.getParent().getPublicId(),
                c.getReplyCount(),
                replies,
                c.getCreatedAt(),
                deleted ? null : c.getEditedAt());
    }
}
