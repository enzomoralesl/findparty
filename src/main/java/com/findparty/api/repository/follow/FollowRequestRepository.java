package com.findparty.api.repository.follow;

import java.util.Collection;
import java.util.Set;

import com.findparty.api.model.follow.FollowRequest;
import com.findparty.api.model.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Pedidos para seguir contas privadas. Um pedido aceito vira uma linha em {@code follows} e some daqui. */
public interface FollowRequestRepository extends JpaRepository<FollowRequest, Long> {

    /** Idempotente: pedir de novo não duplica nem falha. Retorna 1 se criou. */
    @Modifying
    @Query(value = """
            insert into follow_requests (requester_id, target_id) values (:requesterId, :targetId)
            on conflict (requester_id, target_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("requesterId") Long requesterId, @Param("targetId") Long targetId);

    @Modifying
    @Query("delete from FollowRequest r where r.requester.id = :requesterId and r.target.id = :targetId")
    int deleteByPair(@Param("requesterId") Long requesterId, @Param("targetId") Long targetId);

    /** Bloqueio: some qualquer pedido entre os dois, nos dois sentidos. */
    @Modifying
    @Query("""
            delete from FollowRequest r
            where (r.requester.id = :first and r.target.id = :second)
               or (r.requester.id = :second and r.target.id = :first)
            """)
    int deleteBetween(@Param("first") Long first, @Param("second") Long second);

    @Modifying
    @Query("delete from FollowRequest r where r.requester.id = :userId or r.target.id = :userId")
    int deleteAllInvolving(@Param("userId") Long userId);

    boolean existsByRequesterIdAndTargetId(Long requesterId, Long targetId);

    /** Dentre {@code candidateIds}, a quem o usuário pediu para seguir e ainda espera resposta. */
    @Query("select r.target.id from FollowRequest r where r.requester.id = :requesterId and r.target.id in :candidateIds")
    Set<Long> findTargetIdsAmong(@Param("requesterId") Long requesterId,
                                 @Param("candidateIds") Collection<Long> candidateIds);

    /** Pedidos recebidos, mais antigos primeiro, só de contas ativas. */
    @Query(value = """
            select r.requester from FollowRequest r
            where r.target.id = :targetId and r.requester.deletedAt is null and r.requester.enabled = true
            order by r.createdAt asc, r.id asc
            """,
            countQuery = """
            select count(r) from FollowRequest r
            where r.target.id = :targetId and r.requester.deletedAt is null and r.requester.enabled = true
            """)
    Page<User> findIncoming(@Param("targetId") Long targetId, Pageable pageable);

    /** A conta deixou de ser privada: os pedidos pendentes de contas ativas viram follows. */
    @Modifying
    @Query(value = """
            insert into follows (follower_id, followee_id)
            select r.requester_id, r.target_id
            from follow_requests r
            join users u on u.id = r.requester_id and u.deleted_at is null and u.enabled
            where r.target_id = :targetId
            on conflict (follower_id, followee_id) do nothing
            """, nativeQuery = true)
    int promoteAllTo(@Param("targetId") Long targetId);

    @Modifying
    @Query("delete from FollowRequest r where r.target.id = :targetId")
    int deleteAllTo(@Param("targetId") Long targetId);
}
