package com.findparty.api.service.user;

import java.time.LocalDate;
import java.util.Optional;

import com.findparty.api.dto.request.admin.RoleChangeRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.request.user.DeleteAccountRequest;
import com.findparty.api.dto.request.user.UpdateProfileRequest;
import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.exception.ApiException;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.auth.AccountService;
import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.media.MediaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** NOW = 14/11/2026 12h em São Paulo; props() exige 18 anos (app.signup.min-age). */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    static final PasswordEncoder PLAIN = new PasswordEncoder() {
        @Override
        public String encode(CharSequence raw) {
            return "hash:" + raw;
        }

        @Override
        public boolean matches(CharSequence raw, String encoded) {
            return encoded.equals("hash:" + raw);
        }
    };

    @Mock UserRepository users;
    @Mock FollowRepository follows;
    @Mock FollowRequestRepository followRequests;
    @Mock UserBlockRepository blocks;
    @Mock FavoriteRepository favorites;
    @Mock RatingRepository ratings;
    @Mock RefreshTokenService refreshTokens;
    @Mock AccountService accountService;
    @Mock AccountLifecycleService lifecycle;
    @Mock AuditService audit;
    @Mock MediaService media;
    @Mock UserMapper mapper;

    UserService service;
    User me;
    User admin;
    User target;

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.ORGANIZER);
        me.setPasswordHash(PLAIN.encode("Senha@1234"));
        admin = user(2, "admin", Role.ADMIN);
        target = user(5, "alvo", Role.ORGANIZER);
        service = newService(18);
        lenient().when(users.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(users.findById(5L)).thenReturn(Optional.of(target));
        lenient().when(users.findById(2L)).thenReturn(Optional.of(admin));
    }

    private UserService newService(int signupMinAge) {
        return new UserService(users, follows, followRequests, favorites, ratings, PLAIN, refreshTokens,
                accountService, lifecycle, new AccountStatePolicy(), visibility(blocks, follows), currentUser(me, admin),
                new UsernamePolicy(),
                audit, media, mapper, props(signupMinAge), fixedClock());
    }

    private static RegisterRequest registration(String username, LocalDate birthDate) {
        return new RegisterRequest(" Ana Silva ", username, " Ana@Test.dev ", "Senha@1234", " Recife ", "  ", birthDate, true);
    }

    private static UpdateProfileRequest privacy(boolean privateAccount) {
        return new UpdateProfileRequest(null, null, null, null, null, privateAccount);
    }

    private static String codeOf(Throwable t) {
        return ((ApiException) t).getCode();
    }

    // ---------------- cadastro e idade mínima ----------------

    @Test
    void registerNormalizesStoresBirthDateAndTermsAndSendsTheVerificationEmail() {
        service.register(registration("Ana.Silva", LocalDate.of(1998, 3, 2)));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        User user = saved.getValue();
        assertThat(user.getUsername()).isEqualTo("ana.silva");
        assertThat(user.getEmail()).isEqualTo("ana@test.dev");
        assertThat(user.getName()).isEqualTo("Ana Silva");
        assertThat(user.getBio()).isNull();
        assertThat(user.getBirthDate()).isEqualTo(LocalDate.of(1998, 3, 2));
        assertThat(user.getTermsVersion()).isEqualTo("2026-11");
        assertThat(user.getTermsAcceptedAt()).isEqualTo(NOW);
        assertThat(user.getRole()).isEqualTo(Role.USER);
        assertThat(user.isPrivateAccount()).isFalse();
        verify(accountService).sendVerification(user);
    }

    @Test
    void whoTurnsEighteenTodayCanRegisterButNotTheDayBefore() {
        service.register(registration("maior", LocalDate.of(2008, 11, 14)));

        assertThatThrownBy(() -> service.register(registration("menor", LocalDate.of(2008, 11, 15))))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("under-age"));
        verify(users, times(1)).saveAndFlush(any());
        verify(accountService, times(1)).sendVerification(any());
    }

    @Test
    void minimumAgeComesFromTheSignupConfiguration() {
        service = newService(16);

        service.register(registration("dezesseis", LocalDate.of(2010, 11, 14)));

        verify(users).saveAndFlush(any());
    }

    @Test
    void reservedOrTakenUsernameIsRefused() {
        assertThatThrownBy(() -> service.register(registration("Admin", LocalDate.of(1990, 1, 1))))
                .isInstanceOf(BadRequestException.class);

        when(users.existsActiveUsername("ocupado")).thenReturn(true);
        assertThatThrownBy(() -> service.register(registration("ocupado", LocalDate.of(1990, 1, 1))))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("username-taken"));
        verify(users, never()).saveAndFlush(any());
    }

    // ---------------- conta privada ----------------

    @Test
    void closingTheAccountKeepsTheCurrentFollowers() {
        service.updateMe(principal(me), privacy(true));

        assertThat(me.isPrivateAccount()).isTrue();
        verifyNoInteractions(followRequests);
    }

    @Test
    void reopeningTheAccountAcceptsEveryPendingRequest() {
        me.setPrivateAccount(true);

        service.updateMe(principal(me), privacy(false));

        assertThat(me.isPrivateAccount()).isFalse();
        verify(followRequests).promoteAllTo(1L);
        verify(followRequests).deleteAllTo(1L);
    }

    // ---------------- exclusão da própria conta ----------------

    @Test
    void deleteNeedsTheRightPassword() {
        assertThatThrownBy(() -> service.deleteMe(principal(me), new DeleteAccountRequest("errada")))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(lifecycle);
    }

    @Test
    void deleteIsNoLongerBlockedByUpcomingPartiesAndDelegatesTheCleanup() {
        service.deleteMe(principal(me), new DeleteAccountRequest("Senha@1234"));

        verify(lifecycle).delete(me, 1L);
    }

    // ---------------- perfil e busca ----------------

    @Test
    void bannedProfileIsNotFoundForOthersButExistsForAdmin() {
        banned(target);
        when(users.findActiveByUsername("alvo")).thenReturn(Optional.of(target));

        assertThatThrownBy(() -> service.publicProfile("alvo", principal(me))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.publicProfile("alvo", null)).isInstanceOf(NotFoundException.class);

        service.publicProfile("alvo", principal(admin));
        verify(mapper).toPublicProfile(eq(target), any(), eq(FollowStatus.NONE), eq(false));
    }

    @Test
    void peopleWhoBlockedEachOtherAreInvisibleToEachOtherButNotToOthersNorToAdmin() {
        target.setRole(Role.USER);
        when(users.findActiveByUsername("alvo")).thenReturn(Optional.of(target));
        when(blocks.existsEitherWay(5L, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.publicProfile("alvo", principal(me))).isInstanceOf(NotFoundException.class);

        service.publicProfile("alvo", null);
        service.publicProfile("alvo", principal(admin));
        verify(mapper, times(2)).toPublicProfile(eq(target), any(), any(), any());
    }

    @Test
    void theBlockerKeepsFindingWhoTheyBlockedToUnblockThem() {
        when(users.findActiveByUsername("alvo")).thenReturn(Optional.of(target));
        target.setRole(Role.USER);
        lenient().when(blocks.existsEitherWay(5L, 1L)).thenReturn(true);

        assertThat(service.requireExistingByUsername("alvo", me)).isSameAs(target);
    }

    @Test
    void searchHidesWhoBlockedTheViewer() {
        when(users.searchPublic(eq("al"), eq(1L), any())).thenReturn(org.springframework.data.domain.Page.empty());

        service.search(principal(me), "al", PageRequest.of(0, 20));

        verify(users).searchPublic(eq("al"), eq(1L), any());
    }

    @Test
    void profileShowsAPendingRequestToAPrivateAccount() {
        target.setPrivateAccount(true);
        when(users.findActiveByUsername("alvo")).thenReturn(Optional.of(target));
        when(followRequests.existsByRequesterIdAndTargetId(1L, 5L)).thenReturn(true);

        service.publicProfile("alvo", principal(me));

        verify(mapper).toPublicProfile(eq(target), any(), eq(FollowStatus.REQUESTED), eq(false));
    }

    @Test
    void listsTellPendingRequestsApartFromFollowing() {
        User other = user(6, "outra", Role.USER);
        when(follows.findFolloweeIdsAmong(eq(1L), any())).thenReturn(java.util.Set.of(6L));
        when(followRequests.findTargetIdsAmong(eq(1L), any())).thenReturn(java.util.Set.of(5L));

        service.withFollowStatus(new org.springframework.data.domain.PageImpl<>(java.util.List.of(target, other)), me);

        verify(mapper).toSummary(target, FollowStatus.REQUESTED);
        verify(mapper).toSummary(other, FollowStatus.FOLLOWING);
    }

    @Test
    void searchNeedsAtLeastTwoCharacters() {
        assertThatThrownBy(() -> service.search(principal(me), " a ", PageRequest.of(0, 20)))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("query-too-short"));
        verify(users, never()).searchPublic(anyString(), anyLong(), any());
    }

    // ---------------- admin ----------------

    @Test
    void banningDelegatesToTheLifecycleAndIsAudited() {
        when(lifecycle.ban(target, 2L)).thenReturn(3);

        service.setEnabled(principal(admin), 5L, false);

        verify(audit).record(admin, ModerationActionType.USER_DISABLED, "USER", target.getPublicId(),
                "3 festa(s) futura(s) suspensa(s)");
    }

    @Test
    void reactivatingDelegatesToTheLifecycleAndIsAudited() {
        banned(target);
        when(lifecycle.unban(target, 2L)).thenReturn(2);

        service.setEnabled(principal(admin), 5L, true);

        verify(audit).record(admin, ModerationActionType.USER_ENABLED, "USER", target.getPublicId(),
                "2 festa(s) suspensa(s) de volta ao ar");
    }

    @Test
    void banningTwiceDoesNothingTheSecondTime() {
        banned(target);

        service.setEnabled(principal(admin), 5L, false);

        verifyNoInteractions(lifecycle, audit);
    }

    @Test
    void adminCannotBanOrDemoteThemself() {
        assertThatThrownBy(() -> service.setEnabled(principal(admin), 2L, false))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.changeRole(principal(admin), 2L, new RoleChangeRequest(Role.USER)))
                .isInstanceOf(BadRequestException.class);
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        verifyNoInteractions(audit, lifecycle);
    }

    @Test
    void roleChangeEndsSessionsAndIsAudited() {
        service.changeRole(principal(admin), 5L, new RoleChangeRequest(Role.USER));

        verify(lifecycle).changeRole(target, Role.USER);
        verify(refreshTokens).revokeAll(5L);
        verify(audit).record(admin, ModerationActionType.USER_ROLE_CHANGED, "USER", target.getPublicId(),
                "ORGANIZER → USER");
    }

    @Test
    void adminDeleteDelegatesToTheLifecycleAndKeepsTheOriginalUsernameInTheAudit() {
        var publicId = target.getPublicId();
        when(lifecycle.delete(target, 2L)).thenReturn(1);

        service.adminDelete(principal(admin), 5L);

        verify(audit).record(admin, ModerationActionType.USER_DELETED, "USER", publicId,
                "username alvo; 1 festa(s) futura(s) cancelada(s)");
    }
}
