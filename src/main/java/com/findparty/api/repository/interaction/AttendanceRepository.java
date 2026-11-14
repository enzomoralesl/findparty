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

    @EntityGraph(attributePaths = "party")
    Page<Attendance> findByUserIdAndStatus(Long userId, AttendanceStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "party")
    Page<Attendance> findByUserId(Long userId, Pageable pageable);

    /** Participantes de uma festa, priorizando quem o visitante segue. */
    @Query(value = """
            select a.user from Attendance a
            where a.party.id = :partyId and a.status = :status and a.user.deletedAt is null
            order by case when exists (select 1 from Follow f where f.follower.id = :viewerId and f.followee = a.user)
                     then 0 else 1 end, a.createdAt desc
            """,
            countQuery = """
            select count(a) from Attendance a
            where a.party.id = :partyId and a.status = :status and a.user.deletedAt is null
            """)
    Page<User> findAttendees(@Param("partyId") Long partyId,
                             @Param("status") AttendanceStatus status,
                             @Param("viewerId") Long viewerId,
                             Pageable pageable);
}
