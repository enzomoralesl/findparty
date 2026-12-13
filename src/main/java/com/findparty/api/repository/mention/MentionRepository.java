package com.findparty.api.repository.mention;

import java.util.Collection;
import java.util.List;

import com.findparty.api.model.mention.Mention;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MentionRepository extends JpaRepository<Mention, Long> {

    @Query("select m from Mention m join fetch m.mentionedUser where m.comment.id = :commentId")
    List<Mention> findByComment(@Param("commentId") Long commentId);

    @Query("select m from Mention m join fetch m.mentionedUser where m.post.id = :postId")
    List<Mention> findByPost(@Param("postId") Long postId);

    /** Menções de uma página de comentários, numa consulta só. */
    @Query("select m from Mention m join fetch m.mentionedUser where m.comment.id in :commentIds order by m.id")
    List<Mention> findByComments(@Param("commentIds") Collection<Long> commentIds);

    /** Menções de uma página de posts, numa consulta só. */
    @Query("select m from Mention m join fetch m.mentionedUser where m.post.id in :postIds order by m.id")
    List<Mention> findByPosts(@Param("postIds") Collection<Long> postIds);

    /** Conta excluída: as menções a ela deixam de ligar ao perfil (o texto fica como foi escrito). */
    @Modifying
    @Query("delete from Mention m where m.mentionedUser.id = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}
