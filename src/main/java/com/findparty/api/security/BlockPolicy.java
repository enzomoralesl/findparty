package com.findparty.api.security;

import java.util.Set;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserBlockRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Bloqueio entre usuários. Só usuários comuns (papel USER) bloqueiam e são bloqueados: organizadores e
 * administradores ficam de fora nos dois sentidos, e os bloqueios de quem é promovido são desfeitos. Se A
 * bloqueia B:
 * <ul>
 *   <li>B não segue A e não comenta, não publica post nem responde em nada que pertença a A (os posts e os
 *       comentários de A);</li>
 *   <li>os dois não conseguem se mencionar (a menção não é criada e ninguém é avisado);</li>
 *   <li>os perfis ficam invisíveis um para o outro: 404, fora da busca e das listas de seguidores;</li>
 *   <li>para A, o conteúdo de B aparece recolhido; para B, o conteúdo de A não aparece (ver
 *       {@link ContentVisibilityPolicy});</li>
 *   <li>o bloqueio desfaz o follow e os pedidos para seguir, nos dois sentidos.</li>
 * </ul>
 */
@Component
public class BlockPolicy {

    private final UserBlockRepository blocks;

    public BlockPolicy(UserBlockRepository blocks) {
        this.blocks = blocks;
    }

    /** Só usuários comuns participam de bloqueios. */
    public boolean canBeInBlock(User user) {
        return user.getRole() == Role.USER;
    }

    /** Organizador e ADMIN não bloqueiam ninguém, e ninguém bloqueia um organizador ou um ADMIN. */
    public void requireCanBlock(User blocker, User target) {
        if (!canBeInBlock(blocker)) {
            throw new ForbiddenActionException("block-not-allowed",
                    "Organizadores e administradores não bloqueiam usuários");
        }
        if (!canBeInBlock(target)) {
            throw new ForbiddenActionException("block-not-allowed",
                    "Não é possível bloquear organizadores nem administradores");
        }
    }

    public boolean hasBlocked(User blocker, User blocked) {
        return blocks.existsByBlockerIdAndBlockedId(blocker.getId(), blocked.getId());
    }

    /** Um dos dois bloqueou o outro. */
    public boolean isBlockedEitherWay(User first, User second) {
        return blocks.existsEitherWay(first.getId(), second.getId());
    }

    /** Quem se bloqueou não se menciona: vale nos dois sentidos. */
    public boolean canMention(User author, User mentioned) {
        return !isBlockedEitherWay(author, mentioned);
    }

    /**
     * {@code actor} quer agir sobre algo que pertence a {@code owners} (autor do post, autor do comentário
     * respondido, organizador da festa). Donos nulos (festa importada sem organizador) são ignorados.
     */
    public void requireNotBlockedBy(User actor, @Nullable User... owners) {
        for (User owner : owners) {
            if (owner != null && !owner.getId().equals(actor.getId()) && hasBlocked(owner, actor)) {
                throw new ForbiddenActionException("blocked", "Você não pode interagir com o conteúdo deste usuário");
            }
        }
    }

    /** Ids dos usuários que {@code viewerId} bloqueou. */
    public Set<Long> blockedBy(Long viewerId) {
        return blocks.findBlockedIds(viewerId);
    }

    /** Ids dos usuários que bloquearam {@code viewerId}: o conteúdo deles não aparece para ele. */
    public Set<Long> blockersOf(Long viewerId) {
        return blocks.findBlockerIds(viewerId);
    }
}
