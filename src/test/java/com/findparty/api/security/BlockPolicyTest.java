package com.findparty.api.security;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserBlockRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class BlockPolicyTest {

    private final UserBlockRepository blocks = Mockito.mock(UserBlockRepository.class);
    private final BlockPolicy policy = new BlockPolicy(blocks);
    private final User a = user(1, "a", Role.USER);
    private final User b = user(2, "b", Role.USER);
    private final User c = user(3, "c", Role.USER);

    @Test
    void blockedUserCannotActOnAnythingThatBelongsToTheBlocker() {
        when(blocks.existsByBlockerIdAndBlockedId(1L, 2L)).thenReturn(true);

        assertThatThrownBy(() -> policy.requireNotBlockedBy(b, a))
                .isInstanceOf(ForbiddenActionException.class);
        // vários donos (autor do post, autor do comentário): basta um ter bloqueado
        assertThatThrownBy(() -> policy.requireNotBlockedBy(b, c, null, a))
                .isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void theInteractionRuleIsOneWay() {
        when(blocks.existsByBlockerIdAndBlockedId(1L, 2L)).thenReturn(true);

        // quem bloqueou continua podendo agir no que pertence ao bloqueado
        assertThatCode(() -> policy.requireNotBlockedBy(a, b)).doesNotThrowAnyException();
    }

    @Test
    void ownersThatAreNullOrTheActorThemselfAreIgnored() {
        assertThatCode(() -> policy.requireNotBlockedBy(b, (User) null)).doesNotThrowAnyException();
        assertThatCode(() -> policy.requireNotBlockedBy(b, b)).doesNotThrowAnyException();
    }

    @Test
    void onlyRegularUsersBlockAndAreBlocked() {
        User organizer = user(4, "dj", Role.ORGANIZER);
        User admin = user(5, "boss", Role.ADMIN);

        assertThatCode(() -> policy.requireCanBlock(a, b)).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireCanBlock(organizer, b)).isInstanceOf(ForbiddenActionException.class);
        assertThatThrownBy(() -> policy.requireCanBlock(admin, b)).isInstanceOf(ForbiddenActionException.class);
        assertThatThrownBy(() -> policy.requireCanBlock(a, organizer)).isInstanceOf(ForbiddenActionException.class);
        assertThatThrownBy(() -> policy.requireCanBlock(a, admin)).isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void peopleWhoBlockedEachOtherCannotMentionEachOtherInEitherDirection() {
        when(blocks.existsEitherWay(1L, 2L)).thenReturn(true);
        when(blocks.existsEitherWay(2L, 1L)).thenReturn(true);

        assertThat(policy.canMention(a, b)).isFalse();
        assertThat(policy.canMention(b, a)).isFalse();
        assertThat(policy.canMention(a, c)).isTrue();
    }
}
