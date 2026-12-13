package com.findparty.api.repository.interaction;

import java.util.Optional;

import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByUserIdAndPartyId(Long userId, Long partyId);

    /** Presenças do usuário, sem as de festas retiradas do ar pela moderação. */
    @EntityGraph(attributePaths = "party")
    @Query("select a from Attendance a where a.user.id = :userId and a.status = :status and a.party.status <> REMOVIDA")
    Page<Attendance> findByUserIdAndStatus(@Param("userId") Long userId, @Param("status") AttendanceStatus status,
                                           Pageable pageable);

    @EntityGraph(attributePaths = "party")
    @Query("select a from Attendance a where a.user.id = :userId and a.party.status <> REMOVIDA")
    Page<Attendance> findByUserId(@Param("userId") Long userId, Pageable pageable);

    /**
     * Participantes que o visitante pode ver, priorizando quem ele segue. Cada usuário escolhe quem vê a sua
     * presença (todos, só seguidores ou ninguém); conta privada aparece no máximo para os seguidores.
     * {@code seesAll} libera a lista inteira para quem gere a festa e para ADMIN. Contas banidas não
     * aparecem, nem quem bloqueou o visitante ou foi bloqueado por ele.
     */
    @Query(value = """
            select a.user from Attendance a
            where a.party.id = :partyId and a.status = :status and a.user.deletedAt is null and a.user.enabled = true
              and (:seesAll = true
                   or a.user.id = :viewerId
                   or (a.user.attendanceVisibility = EVERYONE and a.user.privateAccount = false)
                   or (a.user.attendanceVisibility <> NOBODY
                       and exists (select 1 from Follow f where f.follower.id = :viewerId and f.followee = a.user)))
              and not exists (select 1 from UserBlock b
                              where (b.blocker = a.user and b.blocked.id = :viewerId)
                                 or (b.blocker.id = :viewerId and b.blocked = a.user))
            order by case when exists (select 1 from Follow f2 where f2.follower.id = :viewerId and f2.followee = a.user)
                     then 0 else 1 end, a.createdAt desc
            """,
            countQuery = """
            select count(a) from Attendance a
            where a.party.id = :partyId and a.status = :status and a.user.deletedAt is null and a.user.enabled = true
              and (:seesAll = true
                   or a.user.id = :viewerId
                   or (a.user.attendanceVisibility = EVERYONE and a.user.privateAccount = false)
                   or (a.user.attendanceVisibility <> NOBODY
                       and exists (select 1 from Follow f where f.follower.id = :viewerId and f.followee = a.user)))
              and not exists (select 1 from UserBlock b
                              where (b.blocker = a.user and b.blocked.id = :viewerId)
                                 or (b.blocker.id = :viewerId and b.blocked = a.user))
            """)
    Page<User> findVisibleAttendees(@Param("partyId") Long partyId,
                                    @Param("status") AttendanceStatus status,
                                    @Param("viewerId") Long viewerId,
                                    @Param("seesAll") boolean seesAll,
                                    Pageable pageable);
}
