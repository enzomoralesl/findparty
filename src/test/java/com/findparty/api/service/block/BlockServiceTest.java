package com.findparty.api.service.block;

import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.support.TestFixtures.blockPolicy;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BlockServiceTest {

    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock FollowRequestRepository followRequests;
    @Mock UserService userService;
    @Mock UserMapper mapper;

    BlockService service;
    User me;
    User other;

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        other = user(2, "other", Role.USER);
        service = new BlockService(blocks, blockPolicy(blocks), follows, followRequests, userService, currentUser(me),
                mapper);
    }

    @Test
    void blockingRemovesFollowsAndFollowRequestsInBothDirections() {
        when(userService.requireExistingByUsername("other", me)).thenReturn(other);
        when(blocks.insertIfAbsent(1L, 2L)).thenReturn(1);

        service.block(principal(me), "other");

        verify(follows).deleteByPair(1L, 2L);
        verify(follows).deleteByPair(2L, 1L);
        verify(followRequests).deleteBetween(1L, 2L);
    }

    @Test
    void blockingAgainIsIdempotent() {
        when(userService.requireExistingByUsername("other", me)).thenReturn(other);
        when(blocks.insertIfAbsent(1L, 2L)).thenReturn(0);

        service.block(principal(me), "other");

        verifyNoInteractions(follows, followRequests);
    }

    @Test
    void cannotBlockYourself() {
        when(userService.requireExistingByUsername("me", me)).thenReturn(me);

        assertThatThrownBy(() -> service.block(principal(me), "me")).isInstanceOf(BadRequestException.class);
        verify(blocks, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void organizersAndAdminsCannotBlockNorBeBlocked() {
        User organizer = user(3, "dj", Role.ORGANIZER);
        User admin = user(4, "boss", Role.ADMIN);
        when(userService.requireExistingByUsername("dj", me)).thenReturn(organizer);
        when(userService.requireExistingByUsername("boss", me)).thenReturn(admin);

        assertThatThrownBy(() -> service.block(principal(me), "dj"))
                .isInstanceOf(ForbiddenActionException.class).hasMessageContaining("organizadores");
        assertThatThrownBy(() -> service.block(principal(me), "boss"))
                .isInstanceOf(ForbiddenActionException.class);

        BlockService asOrganizer = new BlockService(blocks, blockPolicy(blocks), follows, followRequests,
                userService, currentUser(organizer), mapper);
        when(userService.requireExistingByUsername("me", organizer)).thenReturn(me);
        assertThatThrownBy(() -> asOrganizer.block(principal(organizer), "me"))
                .isInstanceOf(ForbiddenActionException.class).hasMessageContaining("não bloqueiam");
        verify(blocks, never()).insertIfAbsent(anyLong(), anyLong());
    }

    @Test
    void unblockRemovesOnlyMyBlock() {
        when(userService.requireExistingByUsername("other", me)).thenReturn(other);

        service.unblock(principal(me), "other");

        verify(blocks).deleteByPair(1L, 2L);
        verify(blocks, never()).deleteByPair(2L, 1L);
    }
}
