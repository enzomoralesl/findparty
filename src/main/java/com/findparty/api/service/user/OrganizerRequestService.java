package com.findparty.api.service.user;

import java.time.Clock;
import java.time.Duration;

import com.findparty.api.dto.request.admin.DecisionNoteRequest;
import com.findparty.api.dto.request.user.OrganizerRequestCreate;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.OrganizerRequestResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.user.OrganizerRequest;
import com.findparty.api.model.user.OrganizerRequestStatus;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.OrganizerRequestRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fluxo USER → ORGANIZER: o usuário solicita e um ADMIN aprova ou rejeita. */
@Service
public class OrganizerRequestService {

    static final Duration RETRY_AFTER_REJECTION = Duration.ofDays(7);

    private final OrganizerRequestRepository requests;
    private final CurrentUserService currentUser;
    private final EmailVerificationPolicy emailPolicy;
    private final AccountStatePolicy accounts;
    private final AccountLifecycleService lifecycle;
    private final AuditService audit;
    private final UserMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrganizerRequestService(OrganizerRequestRepository requests, CurrentUserService currentUser,
                                   EmailVerificationPolicy emailPolicy, AccountStatePolicy accounts,
                                   AccountLifecycleService lifecycle, AuditService audit, UserMapper mapper,
                                   ApplicationEventPublisher events, Clock clock) {
        this.requests = requests;
        this.currentUser = currentUser;
        this.emailPolicy = emailPolicy;
        this.accounts = accounts;
        this.lifecycle = lifecycle;
        this.audit = audit;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public OrganizerRequestResponse create(AuthenticatedUser principal, OrganizerRequestCreate req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        if (me.getRole() != Role.USER) {
            throw new ConflictException("already-organizer", "Você já é organizador ou administrador");
        }
        if (requests.existsByUserIdAndStatus(me.getId(), OrganizerRequestStatus.PENDING)) {
            throw new ConflictException("request-pending", "Você já tem uma solicitação pendente");
        }
        requests.findFirstByUserIdOrderByCreatedAtDesc(me.getId())
                .filter(last -> last.getStatus() == OrganizerRequestStatus.REJECTED && last.getDecidedAt() != null)
                .filter(last -> last.getDecidedAt().plus(RETRY_AFTER_REJECTION).isAfter(clock.instant()))
                .ifPresent(last -> {
                    throw new BusinessRuleException("retry-too-soon",
                            "Sua última solicitação foi rejeitada; tente novamente após 7 dias");
                });
        return mapper.toOrganizerRequest(requests.save(new OrganizerRequest(me, req.message().strip())));
    }

    @Transactional(readOnly = true)
    public OrganizerRequestResponse mine(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        return requests.findFirstByUserIdOrderByCreatedAtDesc(me.getId())
                .map(mapper::toOrganizerRequest)
                .orElseThrow(() -> new NotFoundException("Solicitação"));
    }

    /** Mais antigas primeiro: a fila é atendida por ordem de chegada. */
    @Transactional(readOnly = true)
    public PageResponse<OrganizerRequestResponse> list(OrganizerRequestStatus status, Pageable pageable) {
        Pageable oldestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
        return PageResponse.of(requests.findByStatus(status, oldestFirst), mapper::toOrganizerRequest);
    }

    /**
     * A aprovação muda o papel na mesma transação. O access token antigo ainda diz USER, então a próxima
     * chamada autenticada devolve 401 {@code token-stale} e o cliente renova o token.
     */
    @Transactional
    public OrganizerRequestResponse decide(AuthenticatedUser principal, Long requestId, boolean approve,
                                           DecisionNoteRequest decision) {
        User admin = currentUser.require(principal);
        OrganizerRequest request = requests.findById(requestId).orElseThrow(() -> new NotFoundException("Solicitação"));
        if (request.getStatus() != OrganizerRequestStatus.PENDING) {
            throw new ConflictException("already-decided", "Esta solicitação já foi decidida");
        }
        User user = request.getUser();
        if (approve) {
            // conta banida ou excluída depois de pedir não vira organizadora
            accounts.requireAllActive(user);
        }
        request.decide(approve, admin, decision.note(), clock.instant());
        if (approve && user.getRole() == Role.USER) {
            lifecycle.changeRole(user, Role.ORGANIZER);
        }
        audit.record(admin, approve ? ModerationActionType.ORGANIZER_REQUEST_APPROVED
                : ModerationActionType.ORGANIZER_REQUEST_REJECTED, "USER", user.getPublicId(), decision.note());
        events.publishEvent(new DomainEvent.OrganizerRequestDecided(admin.getId(), user.getId(), approve));
        return mapper.toOrganizerRequest(request);
    }
}
