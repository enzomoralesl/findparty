package com.findparty.api.security;

import com.findparty.api.exception.ConflictException;
import com.findparty.api.model.user.AccountState;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

class AccountStatePolicyTest {

    private final AccountStatePolicy policy = new AccountStatePolicy();
    private final User active = user(1, "ativa", Role.USER);
    private final User bannedUser = banned(user(2, "banida", Role.ORGANIZER));
    private final User deleted = user(3, "excluida", Role.USER);
    private final User viewer = user(4, "viewer", Role.USER);
    private final User admin = user(5, "admin", Role.ADMIN);

    AccountStatePolicyTest() {
        deleted.anonymizeAndDelete(NOW);
    }

    @Test
    void stateIsDerivedFromEnabledAndDeletedAt() {
        assertThat(policy.stateOf(active)).isEqualTo(AccountState.ATIVA);
        assertThat(policy.stateOf(bannedUser)).isEqualTo(AccountState.BANIDA);
        assertThat(policy.stateOf(deleted)).isEqualTo(AccountState.EXCLUIDA);
    }

    @Test
    void bannedProfileExistsOnlyForAdmin() {
        assertThat(policy.isProfileVisibleTo(bannedUser, null)).isFalse();
        assertThat(policy.isProfileVisibleTo(bannedUser, viewer)).isFalse();
        assertThat(policy.isProfileVisibleTo(bannedUser, admin)).isTrue();
    }

    @Test
    void deletedAccountHasNoProfileButItsContentStaysAnonymized() {
        assertThat(policy.isProfileVisibleTo(deleted, admin)).isFalse();
        assertThat(policy.isContentVisibleTo(deleted, viewer)).isTrue();
        assertThat(deleted.getName()).isEqualTo(User.DELETED_NAME);
    }

    @Test
    void bannedContentIsHiddenAndLeavesTheAverages() {
        assertThat(policy.isContentVisibleTo(bannedUser, viewer)).isFalse();
        assertThat(policy.isContentVisibleTo(bannedUser, admin)).isTrue();
        assertThat(policy.countsTowardRatings(bannedUser)).isFalse();
        assertThat(policy.countsTowardRatings(active)).isTrue();
    }

    @Test
    void approvalsRequireEveryAccountToBeActive() {
        assertThatCode(() -> policy.requireAllActive(active, viewer)).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireAllActive(active, bannedUser))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("não está mais ativa");
        assertThatThrownBy(() -> policy.requireAllActive(deleted)).isInstanceOf(ConflictException.class);
    }
}
