package com.findparty.api.repository.user;

import java.util.Set;

import com.findparty.api.model.user.User;
import com.findparty.api.model.user.UserBlock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

    /** Idempotente. Retorna 1 se criou. */
    @Modifying
    @Query(value = """
            insert into user_blocks (blocker_id, blocked_id) values (:blockerId, :blockedId)
            on conflict (blocker_id, blocked_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("blockerId") Long blockerId, @Param("blockedId") Long blockedId);

    @Modifying
    @Query("delete from UserBlock b where b.blocker.id = :blockerId and b.blocked.id = :blockedId")
    int deleteByPair(@Param("blockerId") Long blockerId, @Param("blockedId") Long blockedId);

    @Modifying
    @Query("delete from UserBlock b where b.blocker.id = :userId or b.blocked.id = :userId")
    int deleteAllInvolving(@Param("userId") Long userId);

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    /** Ids de quem o usuário bloqueou (para marcar o conteúdo deles nas listagens). */
    @Query("select b.blocked.id from UserBlock b where b.blocker.id = :blockerId")
    Set<Long> findBlockedIds(@Param("blockerId") Long blockerId);

    /** Ids de quem bloqueou o usuário (essas contas ficam invisíveis para ele). */
    @Query("select b.blocker.id from UserBlock b where b.blocked.id = :blockedId")
    Set<Long> findBlockerIds(@Param("blockedId") Long blockedId);

    @Query("""
            select count(b) > 0 from UserBlock b
            where (b.blocker.id = :first and b.blocked.id = :second)
               or (b.blocker.id = :second and b.blocked.id = :first)
            """)
    boolean existsEitherWay(@Param("first") Long first, @Param("second") Long second);

    @Query(value = "select b.blocked from UserBlock b where b.blocker.id = :blockerId and b.blocked.deletedAt is null order by b.createdAt desc",
            countQuery = "select count(b) from UserBlock b where b.blocker.id = :blockerId and b.blocked.deletedAt is null")
    Page<User> findBlocked(@Param("blockerId") Long blockerId, Pageable pageable);
}
