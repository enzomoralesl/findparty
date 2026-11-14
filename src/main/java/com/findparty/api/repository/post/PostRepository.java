package com.findparty.api.repository.post;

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

    /** Inclui posts removidos/ocultos (usado pela moderação). */
    @EntityGraph(attributePaths = {"author", "party", "party.organizer"})
    Optional<Post> findByPublicId(UUID publicId);

    @EntityGraph(attributePaths = "author")
    @Query("select p from Post p where p.party.id = :partyId and p.deletedAt is null order by p.createdAt desc")
    Page<Post> findActiveByParty(@Param("partyId") Long partyId, Pageable pageable);

    @EntityGraph(attributePaths = {"author", "party"})
    @Query("select p from Post p where p.author.id = :authorId and p.deletedAt is null order by p.createdAt desc")
    Page<Post> findActiveByAuthor(@Param("authorId") Long authorId, Pageable pageable);

    @Modifying
    @Query(value = "update posts set comment_count = greatest(comment_count + :delta, 0) where id = :id", nativeQuery = true)
    void incrementComments(@Param("id") Long id, @Param("delta") int delta);
}
