package com.findparty.api.repository.comment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.comment.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    @EntityGraph(attributePaths = {"author", "party", "party.organizer", "post", "post.party", "post.party.organizer", "parent"})
    Optional<Comment> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = "author")
    @Query("select c from Comment c where c.party.id = :partyId and c.parent is null order by c.createdAt desc")
    Page<Comment> findTopLevelByParty(@Param("partyId") Long partyId, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("select c from Comment c where c.post.id = :postId and c.parent is null order by c.createdAt desc")
    Page<Comment> findTopLevelByPost(@Param("postId") Long postId, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("select c from Comment c where c.parent.id = :parentId order by c.createdAt asc")
    Page<Comment> findReplies(@Param("parentId") Long parentId, Pageable pageable);

    /** Primeiras {@code perParent} respostas de cada comentário de topo da página (evita N+1). */
    @Query(value = """
            select c.* from comments c
            where c.id in (
                select id from (
                    select r.id, row_number() over (partition by r.parent_id order by r.created_at asc) as rn
                    from comments r where r.parent_id in (:parentIds)
                ) ranked where ranked.rn <= :perParent
            )
            order by c.created_at asc
            """, nativeQuery = true)
    List<Comment> findFirstRepliesOf(@Param("parentIds") Collection<Long> parentIds, @Param("perParent") int perParent);

    @Modifying
    @Query(value = "update comments set reply_count = greatest(reply_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementReplies(@Param("id") Long id, @Param("delta") int delta);
}
