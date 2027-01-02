package com.findparty.api.service.interaction;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.AttendanceResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UserService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Presença autodeclarada.
 * <ul>
 *   <li>"vou" (GOING): festa publicada que ainda não terminou, ou festa adiada. A classificação etária é
 *       uma salvaguarda: com a idade mínima de cadastro padrão (18, {@code app.signup.min-age}) todo usuário
 *       já tem a idade de qualquer festa e ela é só informativa; com a idade mínima configurada abaixo de 18,
 *       ela barra o "vou" de quem não tem a idade exigida.</li>
 *   <li>"fui" (ATTENDED): depois do término, até {@code app.attendance.attended-window} (30 dias); não vale
 *       para festas canceladas, adiadas ou suspensas. Exige ter marcado "vou" antes do início OU uma conta com pelo menos
 *       {@code app.attendance.min-account-age} (3 dias): como "fui" libera a avaliação, isso dificulta criar
 *       contas na hora só para avaliar uma festa.</li>
 *   <li>"fui" é pré-requisito para avaliar; não pode ser removido se já houver avaliação.</li>
 * </ul>
 */
@Service
public class AttendanceService {

    private final AttendanceRepository attendances;
    private final PartyRepository parties;
    private final RatingRepository ratings;
    private final PartyLookup lookup;
    private final OrganizerPolicy organizers;
    private final CurrentUserService currentUser;
    private final PartyMapper partyMapper;
    private final UserService userService;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public AttendanceService(AttendanceRepository attendances, PartyRepository parties, RatingRepository ratings,
                             PartyLookup lookup, OrganizerPolicy organizers, CurrentUserService currentUser,
                             PartyMapper partyMapper, UserService userService, ApplicationEventPublisher events,
                             AppProperties props, Clock clock) {
        this.attendances = attendances;
        this.parties = parties;
        this.ratings = ratings;
        this.lookup = lookup;
        this.organizers = organizers;
        this.currentUser = currentUser;
        this.partyMapper = partyMapper;
        this.userService = userService;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public AttendanceResponse set(AuthenticatedUser principal, UUID partyId, AttendanceStatus status) {
        User me = currentUser.require(principal);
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
        if (!party.acceptsGoing(now)) {
            throw new BusinessRuleException("cannot-mark-going", "Só dá para marcar \"vou\" em festas que ainda vão acontecer");
        }
        if (existing.isPresent()) {
            if (existing.get().getStatus() == AttendanceStatus.ATTENDED) {
                throw new ConflictException("already-attended", "Você já marcou que foi a esta festa");
            }
            return existing.get(); // idempotente
        }
        requireOldEnough(me, party);
        Attendance created = attendances.save(Attendance.going(me, party, now));
        parties.incrementGoing(party.getId(), 1);
        events.publishEvent(new DomainEvent.AttendingMarked(me.getId(), party.getId()));
        return created;
    }

    private Attendance markAttended(User me, Party party, Optional<Attendance> existing, Instant now) {
        if (party.getStatus().didNotHappen()) {
            throw new BusinessRuleException("party-did-not-happen", "A festa foi cancelada, adiada ou suspensa");
        }
        if (!party.hasEnded(now)) {
            throw new BusinessRuleException("party-not-ended", "Só dá para marcar \"fui\" depois do término da festa");
        }
        if (now.isAfter(party.getEndsAt().plus(props.attendance().attendedWindow()))) {
            throw new BusinessRuleException("attendance-window-closed",
                    "O prazo para marcar \"fui\" é de " + props.attendance().attendedWindow().toDays() + " dias após a festa");
        }
        if (existing.isPresent()) {
            Attendance attendance = existing.get();
            if (attendance.getStatus() == AttendanceStatus.GOING) {
                Instant goingAt = attendance.getGoingAt();
                boolean saidGoingBeforeStart = goingAt != null && goingAt.isBefore(party.getStartsAt());
                if (!saidGoingBeforeStart) {
                    requireEstablishedAccount(me, now);
                }
                attendance.markAttended(now);
                parties.incrementGoing(party.getId(), -1);
            }
            return attendance;
        }
        requireEstablishedAccount(me, now);
        return attendances.save(Attendance.attended(me, party, now));
    }

    /** Conta criada há pelo menos {@code min-account-age}. */
    private void requireEstablishedAccount(User me, Instant now) {
        if (me.getCreatedAt().plus(props.attendance().minAccountAge()).isAfter(now)) {
            throw new BusinessRuleException("account-too-new", "Contas novas só marcam \"fui\" depois de "
                    + props.attendance().minAccountAge().toDays() + " dias, ou se marcaram \"vou\" antes da festa começar");
        }
    }

    /** Classificação etária, na data da festa. Sem data de nascimento conhecida não há bloqueio. */
    private static void requireOldEnough(User me, Party party) {
        int minimum = party.getAgeRating().minimumAge();
        if (minimum == 0) {
            return;
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(party.getTimezone());
        } catch (DateTimeException e) {
            zone = ZoneId.of("UTC");
        }
        Integer age = me.ageOn(LocalDate.ofInstant(party.getStartsAt(), zone));
        if (age != null && age < minimum) {
            throw new BusinessRuleException("age-restricted", "Esta festa é para maiores de " + minimum + " anos");
        }
    }

    @Transactional
    public void remove(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        Attendance attendance = attendances.findByUserIdAndPartyId(me.getId(), party.getId()).orElse(null);
        if (attendance == null) {
            return; // idempotente
        }
        if (attendance.getStatus() == AttendanceStatus.ATTENDED
                && ratings.existsByUserIdAndPartyId(me.getId(), party.getId())) {
            throw new ConflictException("has-rating", "Remova sua avaliação antes de desmarcar \"fui\"");
        }
        attendances.delete(attendance);
        if (attendance.getStatus() == AttendanceStatus.GOING) {
            parties.incrementGoing(party.getId(), -1);
            events.publishEvent(new DomainEvent.AttendingRemoved(me.getId(), party.getId()));
        }
    }

    /**
     * {@code when}: upcoming (ainda não terminaram, mais as adiadas; a mais próxima primeiro), past (já
     * terminaram; a mais recente primeiro) ou all (padrão, pela data em que a presença foi marcada).
     */
    @Transactional(readOnly = true)
    public PageResponse<AttendanceResponse> mine(AuthenticatedUser principal, @Nullable AttendanceStatus status,
                                                 @Nullable String when, Pageable pageable) {
        User me = currentUser.require(principal);
        Collection<AttendanceStatus> statuses = status == null ? EnumSet.allOf(AttendanceStatus.class) : Set.of(status);
        Page<Attendance> result = switch (when == null ? "all" : when) {
            case "upcoming" -> attendances.findUpcoming(me.getId(), statuses, clock.instant(), pageable);
            case "past" -> attendances.findPast(me.getId(), statuses, clock.instant(), pageable);
            case "all" -> attendances.findAllForUser(me.getId(), statuses, pageable);
            default -> throw new BadRequestException("invalid-filter", "when aceita: upcoming, past, all");
        };
        return PageResponse.of(result, this::toResponse);
    }

    /**
     * Quem vai ou quem foi. Exige login, e cada pessoa só aparece para quem ela permite
     * ({@code attendanceVisibility}). O organizador da festa e ADMIN veem a lista completa.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> attendees(AuthenticatedUser principal, UUID partyId, AttendanceStatus status,
                                               Pageable pageable) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        boolean seesAll = organizers.seesAllAttendees(me, party);
        return userService.withFollowStatus(
                attendances.findVisibleAttendees(party.getId(), status, me.getId(), seesAll, pageable), me);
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
