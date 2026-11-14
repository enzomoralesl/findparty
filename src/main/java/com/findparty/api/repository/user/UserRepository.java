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

    @Query("select u from User u where u.publicId = :publicId and u.deletedAt is null")
    Optional<User> findActiveByPublicId(@Param("publicId") UUID publicId);

    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username) and u.deletedAt is null")
    boolean existsActiveUsername(@Param("username") String username);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    boolean existsActiveEmail(@Param("email") String email);

    boolean existsByRole(Role role);

    @Query("""
            select u from User u
            where u.deletedAt is null and (
                lower(u.username) like lower(concat('%', :q, '%'))
                or lower(u.email) like lower(concat('%', :q, '%'))
                or lower(u.name) like lower(concat('%', :q, '%')))
            """)
    Page<User> search(@Param("q") String q, Pageable pageable);

    List<User> findAllByIdIn(Collection<Long> ids);
}
