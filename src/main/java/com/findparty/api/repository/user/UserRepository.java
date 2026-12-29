package com.findparty.api.repository.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    @Query("select u from User u where lower(u.username) = lower(:username) and u.deletedAt is null")
    Optional<User> findActiveByUsername(@Param("username") String username);

    @Query("""
            select u from User u
            where (lower(u.username) = lower(:login) or lower(u.email) = lower(:login)) and u.deletedAt is null
            """)
    Optional<User> findActiveByLogin(@Param("login") String login);

    @Query("select u from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<User> findActiveByEmail(@Param("email") String email);

    @Query("select u from User u where u.publicId = :publicId and u.deletedAt is null")
    Optional<User> findActiveByPublicId(@Param("publicId") UUID publicId);

    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username) and u.deletedAt is null")
    boolean existsActiveUsername(@Param("username") String username);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    boolean existsActiveEmail(@Param("email") String email);

    boolean existsByRole(Role role);

    /** Contas que podem ser mencionadas: ativas (nem banidas nem excluídas). Usernames já em minúsculas. */
    @Query("select u from User u where u.username in :usernames and u.deletedAt is null and u.enabled = true")
    List<User> findMentionable(@Param("usernames") Collection<String> usernames);

    /** Busca administrativa (inclui e-mail). A ordenação é fixa: o cliente não escolhe a coluna. */
    @Query("""
            select u from User u
            where u.deletedAt is null and (
                lower(u.username) like lower(concat('%', :q, '%')) escape '\\'
                or lower(u.email) like lower(concat('%', :q, '%')) escape '\\'
                or lower(u.name) like lower(concat('%', :q, '%')) escape '\\')
            order by u.createdAt desc, u.id desc
            """)
    Page<User> search(@Param("q") String q, Pageable pageable);

    /**
     * Busca pública de pessoas por nome ou username, com a mesma regra do perfil (ContentVisibilityPolicy):
     * contas banidas e excluídas não aparecem, nem quem tem bloqueio com quem está buscando, em qualquer
     * sentido ({@code blockFilterId}, -1 = sem filtro). Contas privadas aparecem: só o conteúdo delas é fechado.
     */
    @Query("""
            select u from User u
            where u.deletedAt is null and u.enabled = true
              and (lower(u.username) like concat('%', :q, '%') escape '\\' or lower(u.name) like concat('%', :q, '%') escape '\\')
              and not exists (select 1 from UserBlock b
                              where (b.blocker = u and b.blocked.id = :blockFilterId)
                                 or (b.blocked = u and b.blocker.id = :blockFilterId))
            order by u.username asc
            """)
    Page<User> searchPublic(@Param("q") String q, @Param("blockFilterId") long blockFilterId, Pageable pageable);
}
