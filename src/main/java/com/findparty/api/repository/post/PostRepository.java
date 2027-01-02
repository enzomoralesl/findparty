package com.findparty.api.repository.post;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.post.Post;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long> {

    @EntityGraph(attributePaths = {"author", "party", "party.organizer"})
    @Query("select p from Post p where p.publicId = :publicId and p.deletedAt is null")
    Optional<Post> findActiveByPublicId(@Param("publicId") UUID publicId);

    /** Inclui posts removidos ou ocultos (usado pela moderação). */
    @EntityGraph(attributePaths = {"author", "party", "party.organizer"})
    Optional<Post> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = {"author", "party"})
    List<Post> findByPublicIdIn(Collection<UUID> publicIds);

    /**
     * Posts de uma festa, conforme a {@code ContentVisibilityPolicy}: autor banido só com {@code seesBanned}
     * (ADMIN); autor com conta privada só para os seguidores dele, para ele mesmo e com {@code seesPrivate}
     * (quem modera a festa); autor que bloqueou quem está vendo, nunca ({@code blockFilterId}, -1 = sem
     * filtro). {@code viewerId} = -1 para visitante anônimo. Posts de quem o visitante bloqueou não são
     * filtrados aqui: o service os marca como {@code hiddenByBlock}.
     */
    @EntityGraph(attributePaths = "author")
    @Query("""
            select p from Post p
            where p.party.id = :partyId and p.deletedAt is null
              and (:seesBanned = true or p.author.enabled = true or p.author.deletedAt is not null)
              and (p.author.privateAccount = false or :seesPrivate = true or p.author.id = :viewerId
                   or exists (select 1 from Follow f where f.follower.id = :viewerId and f.followee = p.author))
              and not exists (select 1 from UserBlock b where b.blocker = p.author and b.blocked.id = :blockFilterId)
            order by p.createdAt desc
            """)
    Page<Post> findActiveByParty(@Param("partyId") Long partyId, @Param("viewerId") Long viewerId,
                                 @Param("seesBanned") boolean seesBanned, @Param("seesPrivate") boolean seesPrivate,
                                 @Param("blockFilterId") long blockFilterId, Pageable pageable);

    /** Posts do autor, sem os de festas retiradas do ar pela moderação. */
    @EntityGraph(attributePaths = {"author", "party"})
    @Query("""
            select p from Post p
            where p.author.id = :authorId and p.deletedAt is null and p.party.status <> REMOVIDA
            order by p.createdAt desc
            """)
    Page<Post> findActiveByAuthor(@Param("authorId") Long authorId, Pageable pageable);

    @Modifying
    @Query(value = "update posts set comment_count = greatest(comment_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementComments(@Param("id") Long id, @Param("delta") int delta);
}
