package com.findparty.api.service.feed;

import java.time.Clock;
import java.time.Instant;

import com.findparty.api.model.feed.Activity;
import com.findparty.api.model.feed.ActivityType;
import com.findparty.api.repository.feed.ActivityRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Transforma eventos de domínio em entradas do feed. Roda depois do commit, de forma assíncrona (virtual
 * threads): falhas aqui nunca derrubam a ação do usuário. Desfazer a ação apaga a entrada; conteúdo que
 * volta ao ar depois de ocultado por denúncias recupera a entrada com a data original.
 */
@Component
public class ActivityRecorder {

    private static final Logger log = LoggerFactory.getLogger(ActivityRecorder.class);

    private final ActivityRepository activities;
    private final UserRepository users;
    private final PartyRepository parties;
    private final Clock clock;

    public ActivityRecorder(ActivityRepository activities, UserRepository users, PartyRepository parties, Clock clock) {
        this.activities = activities;
        this.users = users;
        this.parties = parties;
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(DomainEvent event) {
        try {
            switch (event) {
                case DomainEvent.PartyPublished e -> add(e, ActivityType.PARTY_CREATED, null, clock.instant());
                case DomainEvent.PartyLiked e -> add(e, ActivityType.PARTY_LIKED, null, clock.instant());
                case DomainEvent.PartyUnliked e ->
                        activities.deleteByActorPartyAndType(e.actorId(), e.partyId(), ActivityType.PARTY_LIKED);
                case DomainEvent.PartyRated e -> add(e, ActivityType.PARTY_RATED, e.ratingId(), clock.instant());
                case DomainEvent.PartyRatingRemoved e ->
                        activities.deleteByTypeAndRef(ActivityType.PARTY_RATED, e.ratingId());
                case DomainEvent.CommentCreated e ->
                        add(e, ActivityType.PARTY_COMMENTED, e.commentId(), clock.instant());
                case DomainEvent.CommentRemoved e ->
                        activities.deleteByTypeAndRef(ActivityType.PARTY_COMMENTED, e.commentId());
                case DomainEvent.CommentRestored e ->
                        add(e, ActivityType.PARTY_COMMENTED, e.commentId(), e.originalAt());
                case DomainEvent.PostCreated e -> add(e, ActivityType.POST_CREATED, e.postId(), clock.instant());
                case DomainEvent.PostRemoved e -> activities.deleteByTypeAndRef(ActivityType.POST_CREATED, e.postId());
                case DomainEvent.PostRestored e -> add(e, ActivityType.POST_CREATED, e.postId(), e.originalAt());
                case DomainEvent.AttendingMarked e -> add(e, ActivityType.ATTENDING, null, clock.instant());
                case DomainEvent.AttendingRemoved e ->
                        activities.deleteByActorPartyAndType(e.actorId(), e.partyId(), ActivityType.ATTENDING);
                default -> {
                    // os demais eventos só geram notificações
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Falha ao registrar atividade {}: {}", event, ex.getMessage());
        }
    }

    /** Ações do sistema (importação) não têm um usuário autor e por isso não entram no feed. */
    private void add(DomainEvent.PartyEvent e, ActivityType type, @Nullable Long refId, Instant at) {
        if (e.actorId() == DomainEvent.SYSTEM) {
            return;
        }
        activities.save(new Activity(users.getReferenceById(e.actorId()), type,
                parties.getReferenceById(e.partyId()), refId, at));
    }
}
