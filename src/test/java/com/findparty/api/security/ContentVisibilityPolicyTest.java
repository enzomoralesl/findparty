package com.findparty.api.security;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.AccountState;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

/**
 * Matriz de visibilidade: estado da conta do autor × papel de quem vê × bloqueio × conta privada × tipo de
 * conteúdo. As expectativas abaixo são a especificação, escrita de forma independente da política:
 * <ul>
 *   <li>autor BANIDO: o conteúdo só aparece para ADMIN; autor EXCLUÍDO: aparece (anonimizado);</li>
 *   <li>autor com conta privada: os posts só aparecem para seguidores, para o próprio autor, para quem modera a
 *       festa e para ADMIN; comentários e avaliações continuam visíveis;</li>
 *   <li>quem vê bloqueou o autor: o item vem marcado como recolhido, para qualquer tipo de conteúdo;</li>
 *   <li>o autor bloqueou quem vê: o item não aparece.</li>
 * </ul>
 * Bloqueios só existem entre usuários comuns (BlockPolicy): organizador e ADMIN entram na matriz sem bloqueio.
 */
class ContentVisibilityPolicyTest {

    enum ViewerRole { ANONIMO, USUARIO, ORGANIZADOR_DA_FESTA, ADMIN }

    enum ContentType { COMENTARIO, POST, AVALIACAO }

    static final long AUTHOR_ID = 1;
    static final long ORGANIZER_ID = 3;

    static Stream<Arguments> matrix() {
        List<Arguments> cases = new ArrayList<>();
        boolean[] both = {false, true};
        for (AccountState state : AccountState.values()) {
            for (ViewerRole role : ViewerRole.values()) {
                for (boolean blocked : both) {
                    for (boolean blockedByAuthor : both) {
                        for (boolean privateAccount : both) {
                            for (boolean follows : both) {
                                if (role == ViewerRole.ANONIMO && (blocked || blockedByAuthor || follows)) {
                                    continue; // visitante anônimo não bloqueia, não é bloqueado e não segue
                                }
                                if (role != ViewerRole.USUARIO && (blocked || blockedByAuthor)) {
                                    continue; // só usuários comuns participam de bloqueios
                                }
                                for (ContentType type : ContentType.values()) {
                                    cases.add(Arguments.of(state, role, blocked, blockedByAuthor, privateAccount,
                                            follows, type));
                                }
                            }
                        }
                    }
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "autor {0}, quem vê {1}, bloqueou o autor={2}, foi bloqueado pelo autor={3}, "
            + "privada={4}, segue={5}, {6}")
    @MethodSource("matrix")
    void visibilityMatrix(AccountState state, ViewerRole role, boolean blocked, boolean blockedByAuthor,
                          boolean privateAccount, boolean follows, ContentType type) {
        User author = user(AUTHOR_ID, "autor", Role.USER);
        author.setPrivateAccount(privateAccount);
        switch (state) {
            case ATIVA -> { }
            case BANIDA -> author.setEnabled(false);
            case EXCLUIDA -> author.anonymizeAndDelete(NOW); // a conta excluída deixa de ser privada
        }
        User organizer = user(ORGANIZER_ID, "org", Role.ORGANIZER);
        Party party = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        User viewerUser = switch (role) {
            case ANONIMO -> null;
            case USUARIO -> user(2, "viewer", Role.USER);
            case ORGANIZADOR_DA_FESTA -> organizer;
            case ADMIN -> user(4, "admin", Role.ADMIN);
        };

        UserBlockRepository blocks = Mockito.mock(UserBlockRepository.class);
        FollowRepository followRepo = Mockito.mock(FollowRepository.class);
        when(blocks.findBlockedIds(anyLong())).thenReturn(blocked ? Set.of(AUTHOR_ID) : Set.of());
        when(blocks.findBlockerIds(anyLong())).thenReturn(blockedByAuthor ? Set.of(AUTHOR_ID) : Set.of());
        when(followRepo.existsByFollowerIdAndFolloweeId(anyLong(), anyLong())).thenReturn(follows);
        ContentVisibilityPolicy policy = visibility(blocks, followRepo);
        Viewer viewer = policy.viewerOf(viewerUser);

        boolean visible = switch (type) {
            case COMENTARIO -> policy.canSeeComment(Comment.onParty(author, party, null, "x"), viewer);
            case POST -> policy.canSeePost(new Post(author, party, "x", List.of()), viewer);
            case AVALIACAO -> policy.canSeeRating(new Rating(author, party, 4, null), viewer);
        };

        boolean admin = role == ViewerRole.ADMIN;
        boolean effectivelyPrivate = privateAccount && state != AccountState.EXCLUIDA;
        boolean bannedHidden = state == AccountState.BANIDA && !admin;
        boolean privateHidden = type == ContentType.POST && effectivelyPrivate
                && !(admin || follows || role == ViewerRole.ORGANIZADOR_DA_FESTA);
        boolean invisibleBlocker = blockedByAuthor; // o conteúdo de quem bloqueou não aparece para o bloqueado
        assertThat(visible).isEqualTo(!bannedHidden && !privateHidden && !invisibleBlocker);
        assertThat(policy.isHiddenByBlock(author, viewer)).isEqualTo(blocked);
    }

    @Test
    void profilesOfPeopleWhoBlockedEachOtherAreInvisibleToEachOtherInBothDirections() {
        UserBlockRepository blocks = Mockito.mock(UserBlockRepository.class);
        ContentVisibilityPolicy policy = visibility(blocks, Mockito.mock(FollowRepository.class));
        User blocker = user(1, "blocker", Role.USER);
        User blockedUser = user(2, "blocked", Role.USER);
        User other = user(3, "other", Role.USER);
        User adminUser = user(4, "admin", Role.ADMIN);
        when(blocks.existsEitherWay(1L, 2L)).thenReturn(true);
        when(blocks.existsEitherWay(2L, 1L)).thenReturn(true);

        assertThat(policy.isProfileVisibleTo(blocker, blockedUser)).isFalse();
        assertThat(policy.isProfileVisibleTo(blockedUser, blocker)).isFalse();
        assertThat(policy.isProfileVisibleTo(blocker, other)).isTrue();
        assertThat(policy.isProfileVisibleTo(blockedUser, other)).isTrue();
        assertThat(policy.isProfileVisibleTo(blocker, null)).isTrue();
        assertThat(policy.isProfileVisibleTo(blocker, adminUser)).isTrue();
        assertThat(policy.isProfileVisibleTo(blocker, blocker)).isTrue();
    }

    // ---------------- listas do perfil de uma conta privada ----------------

    private final FollowRepository follows = Mockito.mock(FollowRepository.class);
    private final ContentVisibilityPolicy policy = visibility(Mockito.mock(UserBlockRepository.class), follows);
    private final User owner = user(1, "dona", Role.USER);
    private final User follower = user(2, "seguidora", Role.USER);
    private final User stranger = user(3, "estranha", Role.USER);
    private final User admin = user(4, "admin", Role.ADMIN);

    private void followed(@Nullable User viewer) {
        when(follows.existsByFollowerIdAndFolloweeId(2L, 1L)).thenReturn(true);
    }

    @Test
    void openAccountListsAreVisibleToEveryone() {
        assertThat(policy.canSeeProfileLists(owner, null)).isTrue();
        assertThat(policy.canSeeProfileLists(owner, stranger)).isTrue();
    }

    @Test
    void privateAccountListsAreVisibleToFollowersTheOwnerAndAdmin() {
        owner.setPrivateAccount(true);
        followed(follower);

        assertThat(policy.canSeeProfileLists(owner, null)).isFalse();
        assertThat(policy.canSeeProfileLists(owner, stranger)).isFalse();
        assertThat(policy.canSeeProfileLists(owner, follower)).isTrue();
        assertThat(policy.canSeeProfileLists(owner, owner)).isTrue();
        assertThat(policy.canSeeProfileLists(owner, admin)).isTrue();
        assertThatThrownBy(() -> policy.requireCanSeeProfileLists(owner, stranger))
                .hasMessageContaining("privada");
    }
}
