package com.findparty.api.service.user;

import java.util.Optional;

import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AuthenticatedUser;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CurrentUserServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final CurrentUserService service = new CurrentUserService(users);

    @Test
    void returnsUserWhenTokenRoleMatches() {
        User u = user(1, "ana", Role.ORGANIZER);
        when(users.findActiveByPublicId(u.getPublicId())).thenReturn(Optional.of(u));

        assertThat(service.require(new AuthenticatedUser(u.getPublicId(), "ana", Role.ORGANIZER))).isSameAs(u);
    }

    @Test
    void demotedAdminWithOldTokenIsRejected() {
        User u = user(1, "ex-admin", Role.USER);
        when(users.findActiveByPublicId(u.getPublicId())).thenReturn(Optional.of(u));

        assertThatThrownBy(() -> service.require(new AuthenticatedUser(u.getPublicId(), "ex-admin", Role.ADMIN)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("renove o token");
    }

    @Test
    void bannedUserIsRejected() {
        User u = user(1, "ana", Role.USER);
        u.setEnabled(false);
        when(users.findActiveByPublicId(u.getPublicId())).thenReturn(Optional.of(u));

        assertThatThrownBy(() -> service.require(new AuthenticatedUser(u.getPublicId(), "ana", Role.USER)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void anonymousIsRejectedByRequireButAllowedByOptional() {
        assertThatThrownBy(() -> service.require(null)).isInstanceOf(UnauthorizedException.class);
        assertThat(service.optional(null)).isEmpty();
    }
}
