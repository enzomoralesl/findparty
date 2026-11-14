package com.findparty.api.model.interaction;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "attendances")
public class Attendance extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AttendanceStatus status = AttendanceStatus.GOING;

    private @Nullable Instant goingAt;

    private @Nullable Instant attendedAt;

    protected Attendance() {
    }

    public static Attendance going(User user, Party party, Instant now) {
        Attendance a = new Attendance();
        a.user = user;
        a.party = party;
        a.status = AttendanceStatus.GOING;
        a.goingAt = now;
        return a;
    }

    public static Attendance attended(User user, Party party, Instant now) {
        Attendance a = new Attendance();
        a.user = user;
        a.party = party;
        a.status = AttendanceStatus.ATTENDED;
        a.attendedAt = now;
        return a;
    }

    public void markAttended(Instant now) {
        this.status = AttendanceStatus.ATTENDED;
        this.attendedAt = now;
    }

    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    public AttendanceStatus getStatus() { return status; }
    public @Nullable Instant getGoingAt() { return goingAt; }
    public @Nullable Instant getAttendedAt() { return attendedAt; }
}
