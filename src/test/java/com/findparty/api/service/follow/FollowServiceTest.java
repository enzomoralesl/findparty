package com.findparty.api.service.follow;

import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;

import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FollowServiceTest {

    @Mock FollowRepository follows;
    @Mock FollowRequestRepository requests;
    @Mock UserBlockRepository blocks;
    @Mock UserService userService;
    @Mock UserMapper mapper;
    @Mock ApplicationEventPublisher events;

    FollowService service;
    User me;
    User openAccount;
    User privateAccount;

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        openAccount = user(2, "aberta", Role.USER);
        privateAccount = user(3, "fechada", Role.USER);
        privateAccount.setPrivateAccount(true);
        service = new FollowService(follows, requests, visibility(blocks, follows),
                new AccountStatePolicy(), userService, currentUser(me, privateAccount), mapper, events);
    }

    @Test
    void followingAnOpenAccountIsImmediate() {
        when(userService.requireVisibleByUsername("aberta", me)).thenReturn(openAccount);
        when(follows.insertIfAbsent(1L, 2L)).thenReturn(1);

        var result = service.follow(principal(me), "aberta");

        assertThat(result.status()).isEqualTo(FollowStatus.FOLLOWING);
        verify(events).publishEvent(new DomainEvent.UserFollowed(1L, 2L));
        verify(requests, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void followingAPrivateAccountCreatesARequest() {
        when(userService.requireVisibleByUsername("fechada", me)).thenReturn(privateAccount);
        when(requests.insertIfAbsent(1L, 3L)).thenReturn(1);

        var result = service.follow(principal(me), "fechada");

        assertThat(result.status()).isEqualTo(FollowStatus.REQUESTED);
        verify(events).publishEvent(new DomainEvent.FollowRequested(1L, 3L));
        verify(follows, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void alreadyFollowingAPrivateAccountStaysFollowing() {
        when(userService.requireVisibleByUsername("fechada", me)).thenReturn(privateAccount);
        when(follows.existsByFollowerIdAndFolloweeId(1L, 3L)).thenReturn(true);

        assertThat(service.follow(principal(me), "fechada").status()).isEqualTo(FollowStatus.FOLLOWING);
        verify(requests, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void betweenPeopleWhoBlockedEachOtherTheProfileDoesNotExistSoFollowingIsNotFound() {
        // o perfil de quem tem bloqueio com quem pede é invisível nos dois sentidos (ContentVisibilityPolicy)
        when(userService.requireVisibleByUsername("aberta", me)).thenThrow(new NotFoundException("Usuário"));

        assertThatThrownBy(() -> service.follow(principal(me), "aberta")).isInstanceOf(NotFoundException.class);
        verify(follows, never()).insertIfAbsent(anyLong(), anyLong());
        verify(requests, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void acceptingARequestTurnsItIntoAFollow() {
        when(userService.requireVisibleByUsername("me", privateAccount)).thenReturn(me);
        when(requests.existsByRequesterIdAndTargetId(1L, 3L)).thenReturn(true);
        when(follows.insertIfAbsent(1L, 3L)).thenReturn(1);

        service.acceptRequest(principal(privateAccount), "me");

        verify(requests).deleteByPair(1L, 3L);
        verify(events).publishEvent(new DomainEvent.FollowRequestAccepted(3L, 1L));
    }

    @Test
    void acceptingRequiresAPendingRequest() {
        when(userService.requireVisibleByUsername("me", privateAccount)).thenReturn(me);

        assertThatThrownBy(() -> service.acceptRequest(principal(privateAccount), "me"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void requestFromAnAccountBannedMeanwhileCannotBeAccepted() {
        // o ADMIN enxerga a conta banida, então o lookup a devolve; a aprovação é recusada mesmo assim
        when(userService.requireVisibleByUsername("me", privateAccount)).thenReturn(banned(me));
        when(requests.existsByRequesterIdAndTargetId(1L, 3L)).thenReturn(true);

        assertThatThrownBy(() -> service.acceptRequest(principal(privateAccount), "me"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("não está mais ativa");
        verify(follows, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void unfollowAlsoCancelsAPendingRequest() {
        when(userService.requireVisibleByUsername("fechada", me)).thenReturn(privateAccount);

        service.unfollow(principal(me), "fechada");

        verify(follows).deleteByPair(1L, 3L);
        verify(requests).deleteByPair(1L, 3L);
    }

    @Test
    void privateAccountListsAreClosedToStrangers() {
        when(userService.requireVisibleByUsername("fechada", me)).thenReturn(privateAccount);

        assertThatThrownBy(() -> service.followers("fechada", principal(me), PageRequest.of(0, 20)))
                .isInstanceOf(ForbiddenActionException.class)
                .hasMessageContaining("privada");
        verify(follows, never()).findFollowers(anyLong(), anyLong(), any());
    }
}
