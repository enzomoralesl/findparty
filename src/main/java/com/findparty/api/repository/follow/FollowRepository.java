package com.findparty.api.repository.follow;

import java.util.Collection;
import java.util.Set;

import com.findparty.api.model.follow.Follow;
import com.findparty.api.model.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FollowRepository extends JpaRepository<Follow, Long> {

    /** Idempotente: seguir de novo não duplica nem falha. Retorna 1 se criou. */
    @Modifying
    @Query(value = """
            insert into follows (follower_id, followee_id) values (:followerId, :followeeId)
            on conflict (follower_id, followee_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("followerId") Long followerId, @Param("followeeId") Long followeeId);

    @Modifying
    @Query("delete from Follow f where f.follower.id = :followerId and f.followee.id = :followeeId")
    int deleteByPair(@Param("followerId") Long followerId, @Param("followeeId") Long followeeId);

    @Modifying
    @Query("delete from Follow f where f.follower.id = :userId or f.followee.id = :userId")
    int deleteAllInvolving(@Param("userId") Long userId);

    boolean existsByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    long countByFolloweeId(Long followeeId);

    long countByFollowerId(Long followerId);

    /**
     * Seguidores visíveis para quem está vendo: sem contas excluídas ou banidas e sem quem tem bloqueio com quem
     * está vendo, em qualquer sentido ({@code blockFilterId}, -1 = sem filtro).
     */
    @Query(value = """
            select f.follower from Follow f
            where f.followee.id = :userId and f.follower.deletedAt is null and f.follower.enabled = true
              and not exists (select 1 from UserBlock b
                              where (b.blocker = f.follower and b.blocked.id = :blockFilterId)
                                 or (b.blocked = f.follower and b.blocker.id = :blockFilterId))
            order by f.createdAt desc
            """,
            countQuery = """
            select count(f) from Follow f
            where f.followee.id = :userId and f.follower.deletedAt is null and f.follower.enabled = true
              and not exists (select 1 from UserBlock b
                              where (b.blocker = f.follower and b.blocked.id = :blockFilterId)
                                 or (b.blocked = f.follower and b.blocker.id = :blockFilterId))
            """)
    Page<User> findFollowers(@Param("userId") Long userId, @Param("blockFilterId") long blockFilterId,
                             Pageable pageable);

    /** Quem o usuário segue, com os mesmos filtros de {@link #findFollowers}. */
    @Query(value = """
            select f.followee from Follow f
            where f.follower.id = :userId and f.followee.deletedAt is null and f.followee.enabled = true
              and not exists (select 1 from UserBlock b
                              where (b.blocker = f.followee and b.blocked.id = :blockFilterId)
                                 or (b.blocked = f.followee and b.blocker.id = :blockFilterId))
            order by f.createdAt desc
            """,
            countQuery = """
            select count(f) from Follow f
            where f.follower.id = :userId and f.followee.deletedAt is null and f.followee.enabled = true
              and not exists (select 1 from UserBlock b
                              where (b.blocker = f.followee and b.blocked.id = :blockFilterId)
                                 or (b.blocked = f.followee and b.blocker.id = :blockFilterId))
            """)
    Page<User> findFollowing(@Param("userId") Long userId, @Param("blockFilterId") long blockFilterId,
                             Pageable pageable);

    /** Dentre {@code candidateIds}, quais o usuário segue (para preencher "followedByMe" numa página). */
    @Query("select f.followee.id from Follow f where f.follower.id = :followerId and f.followee.id in :candidateIds")
    Set<Long> findFolloweeIdsAmong(@Param("followerId") Long followerId, @Param("candidateIds") Collection<Long> candidateIds);
}
