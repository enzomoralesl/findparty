package com.findparty.api.service.interaction;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.AttendanceResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.follow.FollowService;
import com.findparty.api.service.party.PartyLookup;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Presença autodeclarada.
 * <ul>
 *   <li>"vou" (GOING): só antes do término de uma festa PUBLICADA.</li>
 *   <li>"fui" (ATTENDED): depois do término, até {@code app.attendance.attended-window} (30 dias); não exige
 *       "vou" prévio; não vale para festas canceladas.</li>
 *   <li>"fui" é pré-requisito para avaliar; não pode ser removido se já houver avaliação.</li>
 * </ul>
 */
@Service
public class AttendanceService {

    private final AttendanceRepository attendances;
    private final PartyRepository parties;
    private final RatingRepository ratings;
    private final UserRepository users;
    private final PartyLookup lookup;
    private final PartyMapper partyMapper;
    private final FollowService followService;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public AttendanceService(AttendanceRepository attendances, PartyRepository parties, RatingRepository ratings,
                             UserRepository users, PartyLookup lookup, PartyMapper partyMapper,
                             FollowService followService, ApplicationEventPublisher events,
                             AppProperties props, Clock clock) {
        this.attendances = attendances;
        this.parties = parties;
        this.ratings = ratings;
        this.users = users;
        this.lookup = lookup;
        this.partyMapper = partyMapper;
        this.followService = followService;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public AttendanceResponse set(User me, UUID partyId, AttendanceStatus status) {
        Party party = lookup.requirePublic(partyId);
        Instant now = clock.instant();
        Optional<Attendance> existing = attendances.findByUserIdAndPartyId(me.getId(), party.getId());

        Attendance result = switch (status) {
            case GOING -> markGoing(me, party, existing, now);
            case ATTENDED -> markAttended(me, party, existing, now);
        };
        return toResponse(result);
    }

    private Attendance markGoing(User me, Party party, Optional<Attendance> existing, Instant now) {
        if (party.getStatus() != PartyStatus.PUBLICADA || party.hasEnded(now)) {
            throw new BusinessRuleException("cannot-mark-going", "Só dá para marcar \"vou\" antes do fim de uma festa publicada");
        }
        if (existing.isPresent()) {
            if (existing.get().getStatus() == AttendanceStatus.ATTENDED) {
                throw new ConflictException("already-attended", "Você já marcou que foi a esta festa");
            }
            return existing.get(); // idempotente
        }
        Attendance created = attendances.save(Attendance.going(users.getReferenceById(me.getId()), party, now));
        parties.incrementGoing(party.getId(), 1);
        events.publishEvent(new DomainEvent.AttendingMarked(me.getId(), party.getId()));
        return created;
    }

    private Attendance markAttended(User me, Party party, Optional<Attendance> existing, Instant now) {
        if (party.getStatus() == PartyStatus.CANCELADA) {
            throw new BusinessRuleException("party-cancelled", "A festa foi cancelada");
        }
        if (!party.hasEnded(now)) {
            throw new BusinessRuleException("party-not-ended", "Só dá para marcar \"fui\" depois do término da festa");
        }
        if (now.isAfter(party.getEndsAt().plus(props.attendance().attendedWindow()))) {
            throw new BusinessRuleException("attendance-window-closed",
                    "O prazo para marcar \"fui\" é de " + props.attendance().attendedWindow().toDays() + " dias após a festa");
        }
        if (existing.isPresent()) {
            Attendance a = existing.get();
            if (a.getStatus() == AttendanceStatus.GOING) {
                a.markAttended(now);
                parties.incrementGoing(party.getId(), -1);
            }
            return a;
        }
        return attendances.save(Attendance.attended(users.getReferenceById(me.getId()), party, now));
    }

    @Transactional
    public void remove(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        Attendance a = attendances.findByUserIdAndPartyId(me.getId(), party.getId())
                .orElse(null);
        if (a == null) {
            return; // idempotente
        }
        if (a.getStatus() == AttendanceStatus.ATTENDED && ratings.existsByUserIdAndPartyId(me.getId(), party.getId())) {
            throw new ConflictException("has-rating", "Remova sua avaliação antes de desmarcar \"fui\"");
        }
        attendances.delete(a);
        if (a.getStatus() == AttendanceStatus.GOING) {
            parties.incrementGoing(party.getId(), -1);
            events.publishEvent(new DomainEvent.AttendingRemoved(me.getId(), party.getId()));
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AttendanceResponse> mine(User me, @Nullable AttendanceStatus status, Pageable pageable) {
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Attendance> result = status == null
                ? attendances.findByUserId(me.getId(), page)
                : attendances.findByUserIdAndStatus(me.getId(), status, page);
        return PageResponse.of(result, this::toResponse);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> attendees(UUID partyId, AttendanceStatus status, @Nullable User viewer,
                                               Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        Long viewerId = viewer == null ? -1L : viewer.getId();
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return followService.withFollowedByMe(attendances.findAttendees(party.getId(), status, viewerId, page), viewer);
    }

    /** Usado pelo RatingService: o usuário marcou "fui" nesta festa? */
    @Transactional(readOnly = true)
    public boolean hasAttended(Long userId, Long partyId) {
        return attendances.findByUserIdAndPartyId(userId, partyId)
                .map(a -> a.getStatus() == AttendanceStatus.ATTENDED)
                .orElse(false);
    }

    private AttendanceResponse toResponse(Attendance a) {
        return new AttendanceResponse(partyMapper.toSummary(a.getParty()), a.getStatus(), a.getGoingAt(),
                a.getAttendedAt());
    }

}
