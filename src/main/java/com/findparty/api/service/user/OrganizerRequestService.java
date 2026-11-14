package com.findparty.api.service.user;

import java.time.Clock;
import java.time.Duration;

import com.findparty.api.dto.request.user.OrganizerRequestCreate;
import com.findparty.api.dto.request.user.OrganizerRequestDecision;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.OrganizerRequestResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.OrganizerRequest;
import com.findparty.api.model.user.OrganizerRequestStatus;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.OrganizerRequestRepository;
import com.findparty.api.repository.user.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fluxo USER → ORGANIZER: o usuário solicita e um ADMIN aprova ou rejeita. */
@Service
public class OrganizerRequestService {

    static final Duration RETRY_AFTER_REJECTION = Duration.ofDays(7);

    private final OrganizerRequestRepository requests;
    private final UserRepository users;
    private final UserMapper mapper;
    private final Clock clock;

    public OrganizerRequestService(OrganizerRequestRepository requests, UserRepository users,
                                   UserMapper mapper, Clock clock) {
        this.requests = requests;
        this.users = users;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public OrganizerRequestResponse create(User me, OrganizerRequestCreate req) {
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
        User user = users.getReferenceById(me.getId());
        return mapper.toOrganizerRequest(requests.save(new OrganizerRequest(user, req.message().strip())));
    }

    @Transactional(readOnly = true)
    public OrganizerRequestResponse mine(User me) {
        return requests.findFirstByUserIdOrderByCreatedAtDesc(me.getId())
                .map(mapper::toOrganizerRequest)
                .orElseThrow(() -> new NotFoundException("Solicitação"));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrganizerRequestResponse> list(OrganizerRequestStatus status, Pageable pageable) {
        return PageResponse.of(requests.findByStatus(status, pageable), mapper::toOrganizerRequest);
    }

    @Transactional
    public OrganizerRequestResponse decide(User admin, Long requestId, boolean approve, OrganizerRequestDecision decision) {
        OrganizerRequest request = requests.findById(requestId).orElseThrow(() -> new NotFoundException("Solicitação"));
        if (request.getStatus() != OrganizerRequestStatus.PENDING) {
            throw new ConflictException("already-decided", "Esta solicitação já foi decidida");
        }
        User adminRef = users.getReferenceById(admin.getId());
        request.decide(approve, adminRef, decision.note(), clock.instant());
        if (approve) {
            User user = request.getUser();
            if (user.getRole() == Role.USER) {
                user.setRole(Role.ORGANIZER);
            }
            // o access token atual ainda diz USER; o próximo /auth/refresh já emite o token com ORGANIZER
        }
        return mapper.toOrganizerRequest(request);
    }
}
