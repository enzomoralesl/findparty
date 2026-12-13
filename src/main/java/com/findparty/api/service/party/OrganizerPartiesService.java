package com.findparty.api.service.party;

import java.time.Clock;
import java.util.List;

import com.findparty.api.model.party.Party;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.service.event.DomainEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O que acontece com as festas de um organizador quando a conta dele muda de estado.
 * <ul>
 *   <li><b>Banido:</b> as festas que ainda vão acontecer ficam SUSPENSAS (reversível) e quem ia é avisado.</li>
 *   <li><b>Reativado:</b> as suspensas voltam ao status que tinham.</li>
 *   <li><b>Conta excluída:</b> as que ainda vão acontecer, e as suspensas, são canceladas, com aviso a quem
 *       ia; os rascunhos são apagados.</li>
 * </ul>
 * O rebaixamento (perder o papel ORGANIZER) não mexe nas festas: elas continuam publicadas e passam a ser
 * geridas por ADMIN (ver OrganizerPolicy).
 */
@Service
public class OrganizerPartiesService {

    static final String SUSPENDED_REASON = "Organizador suspenso";

    private final PartyRepository parties;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrganizerPartiesService(PartyRepository parties, ApplicationEventPublisher events, Clock clock) {
        this.parties = parties;
        this.events = events;
        this.clock = clock;
    }

    /** Publicadas que não terminaram e adiadas passam a SUSPENSA. Retorna quantas. */
    @Transactional
    public int suspendAllUpcoming(Long organizerId, Long actorId) {
        List<Party> upcoming = parties.findUpcomingOwnedBy(organizerId, clock.instant());
        for (Party party : upcoming) {
            party.suspend(SUSPENDED_REASON);
            events.publishEvent(new DomainEvent.PartySuspended(actorId, party.getId()));
        }
        return upcoming.size();
    }

    /** As suspensas voltam ao status anterior. Uma que já passou é encerrada pelo job de manutenção. */
    @Transactional
    public int resumeSuspended(Long organizerId, Long actorId) {
        List<Party> suspended = parties.findSuspendedOwnedBy(organizerId);
        for (Party party : suspended) {
            party.resume();
            events.publishEvent(new DomainEvent.PartyResumed(actorId, party.getId()));
        }
        return suspended.size();
    }

    /** Cancela tudo o que ainda poderia acontecer (publicadas, adiadas e suspensas). Retorna quantas. */
    @Transactional
    public int cancelAllOpen(Long organizerId, String reason, Long actorId) {
        List<Party> open = parties.findOpenOwnedBy(organizerId, clock.instant());
        for (Party party : open) {
            party.cancel(reason);
            events.publishEvent(new DomainEvent.PartyCancelled(actorId, party.getId()));
        }
        return open.size();
    }

    @Transactional
    public int deleteDrafts(Long organizerId) {
        return parties.deleteDraftsOf(organizerId);
    }
}
