package com.findparty.api.repository.user;

import java.time.Instant;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import com.findparty.api.model.user.UserToken;
import com.findparty.api.model.user.UserTokenType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserTokenRepository extends JpaRepository<UserToken, Long> {

    /** Lock pessimista: o mesmo token não é consumido duas vezes por requisições simultâneas. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from UserToken t join fetch t.user where t.tokenHash = :hash")
    Optional<UserToken> findByHashForUpdate(@Param("hash") String hash);

    /** Um pedido novo invalida os tokens anteriores do mesmo tipo ainda não usados. */
    @Modifying
    @Query("delete from UserToken t where t.user.id = :userId and t.type = :type and t.usedAt is null")
    int deleteUnused(@Param("userId") Long userId, @Param("type") UserTokenType type);

    @Modifying
    @Query("delete from UserToken t where t.user.id = :userId")
    int deleteAllForUser(@Param("userId") Long userId);

    @Modifying
    @Query("delete from UserToken t where t.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") Instant before);
}
