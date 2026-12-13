package com.findparty.api.service.party;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.request.admin.DecisionNoteRequest;
import com.findparty.api.dto.request.party.PartyClaimRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyClaimResponse;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyClaim;
import com.findparty.api.model.party.PartyClaimStatus;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyClaimRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.user.CurrentUserService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reivindicação de festa importada. Uma festa trazida do provedor não tem organizador; um organizador pode
 * pedir para assumi-la e, se um ADMIN aprovar, passa a geri-la como se a tivesse criado (a primeira edição
 * impede que a sincronização a sobrescreva). Isso também evita cadastrar à mão uma festa que já foi importada.
 */
@Service
public class PartyClaimService {

    private final PartyClaimRepository claims;
    private final PartyLookup lookup;
    private final CurrentUserService currentUser;
    private final OrganizerPolicy organizers;
    private final AccountStatePolicy accounts;
    private final AuditService audit;
    private final PartyMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public PartyClaimService(PartyClaimRepository claims, PartyLookup lookup, CurrentUserService currentUser,
                             OrganizerPolicy organizers, AccountStatePolicy accounts, AuditService audit,
                             PartyMapper mapper, ApplicationEventPublisher events, Clock clock) {
        this.claims = claims;
        this.lookup = lookup;
        this.currentUser = currentUser;
        this.organizers = organizers;
        this.accounts = accounts;
        this.audit = audit;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public PartyClaimResponse create(AuthenticatedUser principal, UUID partyId, PartyClaimRequest req) {
        User me = currentUser.require(principal);
        if (!organizers.hasOrganizerRole(me)) {
            throw new ForbiddenActionException("Só organizadores podem reivindicar festas");
        }
        Party party = lookup.requirePublic(partyId);
        if (!party.isImported() || party.getOrganizer() != null) {
            throw new ConflictException("not-claimable", "Só festas importadas e ainda sem organizador podem ser reivindicadas");
        }
        if (claims.existsByPartyIdAndUserIdAndStatus(party.getId(), me.getId(), PartyClaimStatus.PENDING)) {
            throw new ConflictException("claim-pending", "Você já tem uma reivindicação pendente para esta festa");
        }
        return mapper.toClaim(claims.save(new PartyClaim(party, me, req.message().strip())));
    }

    @Transactional(readOnly = true)
    public PageResponse<PartyClaimResponse> list(PartyClaimStatus status, Pageable pageable) {
        return PageResponse.of(claims.findByStatusOldestFirst(status, pageable), mapper::toClaim);
    }

    /** Aprovar entrega a festa ao reivindicante e rejeita as outras reivindicações pendentes dela. */
    @Transactional
    public PartyClaimResponse decide(AuthenticatedUser principal, Long claimId, boolean approve,
                                     DecisionNoteRequest decision) {
        User admin = currentUser.require(principal);
        PartyClaim claim = claims.findDetailedById(claimId).orElseThrow(() -> new NotFoundException("Reivindicação"));
        if (claim.getStatus() != PartyClaimStatus.PENDING) {
            throw new ConflictException("already-decided", "Esta reivindicação já foi decidida");
        }
        Party party = claim.getParty();
        Instant now = clock.instant();
        if (approve) {
            if (party.getOrganizer() != null) {
                throw new ConflictException("not-claimable", "A festa já tem organizador");
            }
            // a festa só é entregue a uma conta ativa que ainda é organizadora
            accounts.requireAllActive(claim.getUser());
            if (!organizers.hasOrganizerRole(claim.getUser())) {
                throw new ConflictException("organizer-role-required", "Quem reivindicou não é mais organizador");
            }
            party.assignOrganizer(claim.getUser());
            for (PartyClaim other : claims.findByPartyIdAndStatus(party.getId(), PartyClaimStatus.PENDING)) {
                if (!other.getId().equals(claim.getId())) {
                    other.decide(false, admin, "Outra reivindicação foi aprovada", now);
                    events.publishEvent(new DomainEvent.PartyClaimDecided(admin.getId(), party.getId(),
                            other.getUser().getId(), false));
                }
            }
        }
        claim.decide(approve, admin, decision.note(), now);
        audit.record(admin, approve ? ModerationActionType.PARTY_CLAIM_APPROVED : ModerationActionType.PARTY_CLAIM_REJECTED,
                PartyService.AUDIT_TARGET, party.getPublicId(), "reivindicante " + claim.getUser().getUsername());
        events.publishEvent(new DomainEvent.PartyClaimDecided(admin.getId(), party.getId(), claim.getUser().getId(), approve));
        return mapper.toClaim(claim);
    }
}
