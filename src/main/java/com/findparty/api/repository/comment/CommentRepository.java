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

/**
 * Listagens de comentários. Os parâmetros de visibilidade vêm da {@code ContentVisibilityPolicy.Viewer}:
 * <ul>
 *   <li>{@code seesBanned} (ADMIN): mostra também os comentários de contas banidas; os de contas excluídas
 *       sempre aparecem, anonimizados;</li>
 *   <li>{@code blockFilterId}: esconde os comentários de quem bloqueou essa pessoa (-1 = sem filtro, para
 *       visitante anônimo e para ADMIN);</li>
 *   <li>comentários de quem o visitante bloqueou NÃO são filtrados aqui: vêm na página e o service os marca
 *       como {@code hiddenByBlock}.</li>
 * </ul>
 * Um comentário de topo removido só continua listado (como "[removido]") enquanto tiver respostas.
 */
public interface CommentRepository extends JpaRepository<Comment, Long> {

    @EntityGraph(attributePaths = {"author", "party", "party.organizer", "post", "post.author", "post.party",
            "post.party.organizer", "parent", "parent.author"})
    Optional<Comment> findByPublicId(UUID publicId);

    /** Inclui comentários removidos ou ocultos (usado pela moderação). */
    @EntityGraph(attributePaths = {"author", "party", "post", "post.party"})
    List<Comment> findByPublicIdIn(Collection<UUID> publicIds);

    @EntityGraph(attributePaths = "author")
    @Query("""
            select c from Comment c
            where c.party.id = :partyId and c.parent is null
              and (c.deletedAt is null or c.replyCount > 0)
              and (:seesBanned = true or c.author.enabled = true or c.author.deletedAt is not null)
              and not exists (select 1 from UserBlock b where b.blocker = c.author and b.blocked.id = :blockFilterId)
            order by c.createdAt desc
            """)
    Page<Comment> findTopLevelByParty(@Param("partyId") Long partyId, @Param("seesBanned") boolean seesBanned,
                                      @Param("blockFilterId") long blockFilterId, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("""
            select c from Comment c
            where c.post.id = :postId and c.parent is null
              and (c.deletedAt is null or c.replyCount > 0)
              and (:seesBanned = true or c.author.enabled = true or c.author.deletedAt is not null)
              and not exists (select 1 from UserBlock b where b.blocker = c.author and b.blocked.id = :blockFilterId)
            order by c.createdAt desc
            """)
    Page<Comment> findTopLevelByPost(@Param("postId") Long postId, @Param("seesBanned") boolean seesBanned,
                                     @Param("blockFilterId") long blockFilterId, Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("""
            select c from Comment c
            where c.parent.id = :parentId and c.deletedAt is null
              and (:seesBanned = true or c.author.enabled = true or c.author.deletedAt is not null)
              and not exists (select 1 from UserBlock b where b.blocker = c.author and b.blocked.id = :blockFilterId)
            order by c.createdAt asc
            """)
    Page<Comment> findReplies(@Param("parentId") Long parentId, @Param("seesBanned") boolean seesBanned,
                              @Param("blockFilterId") long blockFilterId, Pageable pageable);

    /** Primeiras {@code perParent} respostas visíveis de cada comentário de topo da página (evita N+1). */
    @Query(value = """
            select c.* from comments c
            where c.id in (
                select id from (
                    select r.id, row_number() over (partition by r.parent_id order by r.created_at asc) as rn
                    from comments r
                    join users u on u.id = r.author_id
                    where r.parent_id in (:parentIds) and r.deleted_at is null
                      and (cast(:seesBanned as boolean) or u.enabled or u.deleted_at is not null)
                      and not exists (select 1 from user_blocks b
                                      where b.blocker_id = r.author_id and b.blocked_id = :blockFilterId)
                ) ranked where ranked.rn <= :perParent
            )
            order by c.created_at asc
            """, nativeQuery = true)
    List<Comment> findFirstRepliesOf(@Param("parentIds") Collection<Long> parentIds,
                                     @Param("seesBanned") boolean seesBanned,
                                     @Param("blockFilterId") long blockFilterId,
                                     @Param("perParent") int perParent);

    @Modifying
    @Query(value = "update comments set reply_count = greatest(reply_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementReplies(@Param("id") Long id, @Param("delta") int delta);
}
