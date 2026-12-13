package com.findparty.api.security;

import java.util.Set;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Quem vê o quê. É a única fonte das regras de visibilidade de conteúdo, usada por todas as listagens
 * (comentários, posts, avaliações, feed, busca) e pelo acesso direto pelo link.
 * <ul>
 *   <li><b>Conta banida:</b> o conteúdo some para todos, menos para ADMIN.</li>
 *   <li><b>Conta privada:</b> as listas do perfil (posts, avaliações, seguidores, seguindo) e os posts dela
 *       só aparecem para seguidores aprovados, para ela mesma e para ADMIN. Quem modera a festa também vê os
 *       posts feitos nela. Comentários e avaliações ficam públicos: são participações em conversas e em
 *       médias que pertencem à festa.</li>
 *   <li><b>Bloqueio, lado de quem bloqueou:</b> todo conteúdo do bloqueado (comentário, post ou avaliação) vem
 *       marcado com {@code hiddenByBlock}: o cliente o mostra recolhido, como "conteúdo de usuário
 *       bloqueado", e expande a pedido. Nada é omitido, e não há exceção por tipo de conteúdo.</li>
 *   <li><b>Bloqueio, lado de quem foi bloqueado:</b> os comentários, posts e avaliações de quem bloqueou não
 *       aparecem para ele.</li>
 *   <li><b>Bloqueio, perfis:</b> nos dois sentidos, o perfil de um não existe para o outro (404, sem revelar
 *       que existe), e eles somem da busca e das listas de seguidores e seguindo um do outro. Uma menção a um
 *       deles feita por terceiros continua aparecendo; só o perfil não abre.</li>
 * </ul>
 * Só usuários comuns participam de bloqueios ({@link BlockPolicy}). ADMIN vê tudo, inclusive contas banidas.
 */
@Component
public class ContentVisibilityPolicy {

    /** Id usado nas consultas quando quem vê é um visitante anônimo. */
    public static final long ANONYMOUS_ID = -1L;

    private final BlockPolicy blocks;
    private final FollowRepository follows;
    private final AccountStatePolicy accounts;
    private final OrganizerPolicy organizers;

    public ContentVisibilityPolicy(BlockPolicy blocks, FollowRepository follows, AccountStatePolicy accounts,
                                   OrganizerPolicy organizers) {
        this.blocks = blocks;
        this.follows = follows;
        this.accounts = accounts;
        this.organizers = organizers;
    }

    /** Quem está vendo, com o que as listagens precisam saber dele. Montado uma vez por requisição. */
    public Viewer viewerOf(@Nullable User user) {
        if (user == null) {
            return new Viewer(null, Set.of(), Set.of());
        }
        return new Viewer(user, blocks.blockedBy(user.getId()), blocks.blockersOf(user.getId()));
    }

    /**
     * {@code blockedIds}: quem esta pessoa bloqueou (conteúdo vem recolhido). {@code blockerIds}: quem a
     * bloqueou (fica invisível para ela).
     */
    public record Viewer(@Nullable User user, Set<Long> blockedIds, Set<Long> blockerIds) {

        /** Id para as consultas; {@link #ANONYMOUS_ID} quando não há login. */
        public long id() {
            return user == null ? ANONYMOUS_ID : user.getId();
        }

        /** Só ADMIN vê o conteúdo de contas banidas, e ele também não é afetado por bloqueios. */
        public boolean seesBanned() {
            return user != null && user.isAdmin();
        }

        public boolean hasBlocked(User author) {
            return blockedIds.contains(author.getId());
        }

        /** O autor bloqueou quem está vendo: fica invisível para ele (exceto para ADMIN). */
        public boolean isBlockedBy(User author) {
            return !seesBanned() && blockerIds.contains(author.getId());
        }

        /**
         * Id de quem está vendo para os filtros de bloqueio das consultas: "o autor bloqueou quem está vendo"
         * (conteúdo) e "um bloqueou o outro" (busca e listas de pessoas). ADMIN e visitante anônimo não são
         * filtrados ({@link #ANONYMOUS_ID}).
         */
        public long blockFilterId() {
            return seesBanned() ? ANONYMOUS_ID : id();
        }
    }

    // ---------------- perfil ----------------

    /**
     * O perfil existe para quem está vendo? Conta banida só para ADMIN; conta excluída para ninguém; entre duas
     * pessoas que se bloquearam, o perfil de uma não existe para a outra, nos dois sentidos.
     */
    public boolean isProfileVisibleTo(User subject, @Nullable User viewer) {
        if (!accounts.isProfileVisibleTo(subject, viewer)) {
            return false;
        }
        return viewer == null || viewer.isAdmin() || viewer.getId().equals(subject.getId())
                || !blocks.isBlockedEitherWay(subject, viewer);
    }

    // ---------------- conta banida e bloqueio ----------------

    public boolean isAuthorVisible(User author, Viewer viewer) {
        return accounts.isContentVisibleTo(author, viewer.user()) && !viewer.isBlockedBy(author);
    }

    public boolean canSeeComment(Comment comment, Viewer viewer) {
        return isAuthorVisible(comment.getAuthor(), viewer);
    }

    public boolean canSeeRating(Rating rating, Viewer viewer) {
        return isAuthorVisible(rating.getUser(), viewer);
    }

    // ---------------- conta privada ----------------

    /** Listas do perfil de uma conta privada: seguidores aprovados, a própria pessoa e ADMIN. */
    public boolean canSeeProfileLists(User subject, @Nullable User viewer) {
        if (!subject.isPrivateAccount()) {
            return true;
        }
        return viewer != null && (viewer.getId().equals(subject.getId()) || viewer.isAdmin()
                || follows.existsByFollowerIdAndFolloweeId(viewer.getId(), subject.getId()));
    }

    public void requireCanSeeProfileLists(User subject, @Nullable User viewer) {
        if (!canSeeProfileLists(subject, viewer)) {
            throw new ForbiddenActionException("private-account", "Esta conta é privada; siga-a para ver o conteúdo");
        }
    }

    /** Quem modera a festa (organizador em exercício ou ADMIN) vê os posts de contas privadas feitos nela. */
    public boolean seesPrivatePostsOf(Party party, Viewer viewer) {
        return viewer.user() != null && organizers.canModerateContent(viewer.user(), party);
    }

    public boolean canSeePost(Post post, Viewer viewer) {
        User author = post.getAuthor();
        if (!isAuthorVisible(author, viewer)) {
            return false;
        }
        if (!author.isPrivateAccount()) {
            return true;
        }
        return seesPrivatePostsOf(post.getParty(), viewer) || canSeeProfileLists(author, viewer.user());
    }

    // ---------------- bloqueio ----------------

    /** O autor foi bloqueado por quem está vendo: o conteúdo vem marcado para ser exibido recolhido. */
    public boolean isHiddenByBlock(User author, Viewer viewer) {
        return viewer.hasBlocked(author);
    }
}
