package com.findparty.api.service.user;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.findparty.api.model.party.PartyClaimStatus;
import com.findparty.api.model.user.OrganizerRequestStatus;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.notification.NotificationRepository;
import com.findparty.api.repository.party.PartyClaimRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.AccountCleanupRepository;
import com.findparty.api.repository.user.OrganizerRequestRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserTokenRepository;
import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.party.OrganizerPartiesService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mudanças de estado da conta (ATIVA, BANIDA, EXCLUIDA) e tudo o que elas arrastam, sempre na mesma
 * transação. O que cada estado permite ver e fazer está na {@code AccountStatePolicy}.
 */
@Service
public class AccountLifecycleService {

    static final String DELETED_ORGANIZER_REASON = "Conta do organizador excluída";

    private final FollowRepository follows;
    private final FollowRequestRepository followRequests;
    private final UserBlockRepository blocks;
    private final UserTokenRepository userTokens;
    private final NotificationRepository notifications;
    private final RatingRepository ratings;
    private final PartyRepository parties;
    private final OrganizerRequestRepository organizerRequests;
    private final PartyClaimRepository partyClaims;
    private final AccountCleanupRepository cleanup;
    private final OrganizerPartiesService organizerParties;
    private final RefreshTokenService refreshTokens;
    private final Clock clock;

    public AccountLifecycleService(FollowRepository follows, FollowRequestRepository followRequests,
                                   UserBlockRepository blocks, UserTokenRepository userTokens,
                                   NotificationRepository notifications, RatingRepository ratings,
                                   PartyRepository parties, OrganizerRequestRepository organizerRequests,
                                   PartyClaimRepository partyClaims, AccountCleanupRepository cleanup,
                                   OrganizerPartiesService organizerParties, RefreshTokenService refreshTokens,
                                   Clock clock) {
        this.follows = follows;
        this.followRequests = followRequests;
        this.blocks = blocks;
        this.userTokens = userTokens;
        this.notifications = notifications;
        this.ratings = ratings;
        this.parties = parties;
        this.organizerRequests = organizerRequests;
        this.partyClaims = partyClaims;
        this.cleanup = cleanup;
        this.organizerParties = organizerParties;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    /**
     * Banimento: revoga as sessões e bloqueia o login, suspende as festas que ainda vão acontecer (quem ia é
     * avisado) e tira as avaliações do usuário das médias. O conteúdo dele some para os demais (ver
     * AccountStatePolicy). Retorna quantas festas foram suspensas.
     */
    @Transactional
    public int ban(User user, Long adminId) {
        user.setEnabled(false);
        refreshTokens.revokeAll(user.getId());
        int suspended = organizerParties.suspendAllUpcoming(user.getId(), adminId);
        recomputeRatingsOf(user.getId());
        return suspended;
    }

    /**
     * Muda o papel. Só usuários comuns participam de bloqueios (BlockPolicy): quem vira organizador ou ADMIN
     * perde os bloqueios que fez e os que recebeu.
     */
    @Transactional
    public void changeRole(User user, Role role) {
        user.setRole(role);
        if (role != Role.USER) {
            blocks.deleteAllInvolving(user.getId());
        }
    }

    /** Fim do banimento: o conteúdo volta, as festas suspensas voltam ao ar e as médias são recalculadas. */
    @Transactional
    public int unban(User user, Long adminId) {
        user.setEnabled(true);
        int resumed = organizerParties.resumeSuspended(user.getId(), adminId);
        recomputeRatingsOf(user.getId());
        return resumed;
    }

    /**
     * Exclusão da conta (pelo dono ou por ADMIN):
     * <ul>
     *   <li>solicitações de organizador e reivindicações pendentes são canceladas;</li>
     *   <li>festas que ainda vão acontecer são canceladas, com aviso a quem ia; rascunhos são apagados;</li>
     *   <li>follows (de usuários e de locais, nos dois sentidos), pedidos para seguir, likes, favoritos,
     *       presenças "vou" e entradas do feed são removidos, com os contadores ajustados;</li>
     *   <li>as avaliações são removidas e as médias recalculadas;</li>
     *   <li>comentários e posts ficam no ar, assinados por "Conta excluída", para preservar as conversas;</li>
     *   <li>os dados pessoais são anonimizados (LGPD).</li>
     * </ul>
     * Retorna quantas festas foram canceladas.
     */
    @Transactional
    public int delete(User user, Long actorId) {
        Long id = user.getId();
        Instant now = clock.instant();
        organizerRequests.closePendingOf(id, OrganizerRequestStatus.PENDING, OrganizerRequestStatus.CANCELLED, now);
        partyClaims.closePendingOf(id, PartyClaimStatus.PENDING, PartyClaimStatus.CANCELLED, now);
        int cancelled = organizerParties.cancelAllOpen(id, DELETED_ORGANIZER_REASON, actorId);
        organizerParties.deleteDrafts(id);

        cleanup.removeLikes(id);
        cleanup.removeFavorites(id);
        cleanup.removeGoing(id);
        cleanup.removeVenueFollows(id);
        cleanup.removeActivities(id);
        cleanup.removeMentionsOf(id);

        List<Long> ratedParties = ratings.findPartyIdsByUserId(id);
        ratings.deleteAllByUserId(id);
        if (!ratedParties.isEmpty()) {
            parties.recomputeRatings(ratedParties);
        }

        follows.deleteAllInvolving(id);
        followRequests.deleteAllInvolving(id);
        blocks.deleteAllInvolving(id);
        userTokens.deleteAllForUser(id);
        notifications.deleteAllForRecipient(id);
        refreshTokens.revokeAll(id);
        user.anonymizeAndDelete(now);
        return cancelled;
    }

    private void recomputeRatingsOf(Long userId) {
        List<Long> ratedParties = ratings.findPartyIdsByUserId(userId);
        if (!ratedParties.isEmpty()) {
            parties.recomputeRatings(ratedParties);
        }
    }
}
