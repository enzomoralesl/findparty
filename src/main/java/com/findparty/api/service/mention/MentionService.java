package com.findparty.api.service.mention;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.mention.Mention;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.mention.MentionRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.BlockPolicy;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.util.Mentions;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Menções ({@code @username}) em comentários e posts.
 * <ul>
 *   <li>O texto fica como foi escrito; cada menção válida vira uma linha em {@code mentions}, que o cliente usa
 *       para transformar o trecho em link para o perfil.</li>
 *   <li>Só contas ativas são mencionadas; até {@link Mentions#MAX_PER_TEXT} pessoas por texto.</li>
 *   <li>Quem se bloqueou não se menciona, nos dois sentidos ({@link BlockPolicy#canMention}): o trecho fica como
 *       texto comum, sem link e sem aviso, e nada revela o bloqueio.</li>
 *   <li>Quem é mencionado pela primeira vez num texto recebe {@code COMMENT_MENTION} ou {@code POST_MENTION},
 *       desde que consiga ver o conteúdo e não receba já o aviso de resposta ou de comentário no seu post.</li>
 *   <li>As menções aparecem para todos que veem o conteúdo. Se quem está vendo não pode abrir o perfil
 *       mencionado (conta banida, bloqueio), a menção continua aparecendo e o perfil responde 404.</li>
 * </ul>
 */
@Service
public class MentionService {

    private final MentionRepository mentions;
    private final UserRepository users;
    private final BlockPolicy blocks;
    private final ContentVisibilityPolicy visibility;
    private final ApplicationEventPublisher events;

    public MentionService(MentionRepository mentions, UserRepository users, BlockPolicy blocks,
                          ContentVisibilityPolicy visibility, ApplicationEventPublisher events) {
        this.mentions = mentions;
        this.users = users;
        this.blocks = blocks;
        this.visibility = visibility;
        this.events = events;
    }

    /** Grava as menções de um comentário novo ou editado. Devolve as menções que valem. */
    @Transactional
    public List<MentionResponse> syncComment(Comment comment) {
        Synced synced = sync(comment.getAuthor(), comment.getText(), mentions.findByComment(comment.getId()),
                (user, handle) -> Mention.inComment(comment, user, handle));
        User alreadyNotified = alreadyNotifiedAbout(comment);
        UUID thread = comment.getParent() == null ? comment.getPublicId() : comment.getParent().getPublicId();
        synced.added().stream()
                .filter(user -> alreadyNotified == null || !alreadyNotified.getId().equals(user.getId()))
                .filter(user -> comment.getPost() == null
                        || visibility.canSeePost(comment.getPost(), visibility.viewerOf(user)))
                .forEach(user -> events.publishEvent(new DomainEvent.UserMentioned(comment.getAuthor().getId(),
                        comment.targetParty().getId(), user.getId(), false, thread)));
        return toResponses(synced.current());
    }

    /** Grava as menções de um post novo ou editado. Devolve as menções que valem. */
    @Transactional
    public List<MentionResponse> syncPost(Post post) {
        Synced synced = sync(post.getAuthor(), post.getText(), mentions.findByPost(post.getId()),
                (user, handle) -> Mention.inPost(post, user, handle));
        synced.added().stream()
                .filter(user -> visibility.canSeePost(post, visibility.viewerOf(user)))
                .forEach(user -> events.publishEvent(new DomainEvent.UserMentioned(post.getAuthor().getId(),
                        post.getParty().getId(), user.getId(), true, post.getPublicId())));
        return toResponses(synced.current());
    }

    @Transactional(readOnly = true)
    public List<MentionResponse> ofComment(Comment comment) {
        return toResponses(mentions.findByComment(comment.getId()));
    }

    @Transactional(readOnly = true)
    public List<MentionResponse> ofPost(Post post) {
        return toResponses(mentions.findByPost(post.getId()));
    }

    /** Menções de uma página de comentários, por id do comentário. */
    @Transactional(readOnly = true)
    public Map<Long, List<MentionResponse>> ofComments(Collection<Comment> comments) {
        if (comments.isEmpty()) {
            return Map.of();
        }
        return group(mentions.findByComments(ids(comments, Comment::getId)), m -> m.getComment().getId());
    }

    /** Menções de uma página de posts, por id do post. */
    @Transactional(readOnly = true)
    public Map<Long, List<MentionResponse>> ofPosts(Collection<Post> posts) {
        if (posts.isEmpty()) {
            return Map.of();
        }
        return group(mentions.findByPosts(ids(posts, Post::getId)), m -> m.getPost().getId());
    }

    // ------------------------------------------------------------------------------------------------

    private interface MentionFactory {
        Mention create(User user, String handle);
    }

    /** {@code current}: as menções que valem, na ordem do texto. {@code added}: quem foi mencionado agora. */
    private record Synced(List<Mention> current, List<User> added) {
    }

    /**
     * Compara as menções do texto com as gravadas: mantém as que continuam no texto, cria as novas e apaga as
     * que saíram. As mantidas são resolvidas pelo handle gravado, para uma menção não se perder quando o
     * mencionado troca de username e o autor edita o texto. Mantidas e novas passam de novo pela regra de
     * bloqueio. A mesma pessoa nunca é apagada e recriada no mesmo texto (o índice único não deixaria, porque
     * o Hibernate grava os inserts antes dos deletes): se o texto passou a escrevê-la pelo username novo, a
     * menção gravada é reaproveitada com o handle novo, sem aviso de novo.
     */
    private Synced sync(User author, String text, List<Mention> existing, MentionFactory factory) {
        List<String> handles = Mentions.extractHandles(text);
        Map<String, Mention> existingByHandle = existing.stream()
                .collect(Collectors.toMap(Mention::getHandle, m -> m, (a, b) -> a));
        Map<Long, Mention> existingByUser = existing.stream()
                .collect(Collectors.toMap(m -> m.getMentionedUser().getId(), m -> m, (a, b) -> a));

        List<Mention> current = new ArrayList<>();
        List<User> added = new ArrayList<>();
        Set<Long> mentionedIds = new HashSet<>();
        for (String handle : handles) {
            Mention old = existingByHandle.get(handle);
            if (old != null && blocks.canMention(author, old.getMentionedUser())
                    && mentionedIds.add(old.getMentionedUser().getId())) {
                current.add(old);
            }
        }
        List<String> toResolve = handles.stream().filter(h -> !existingByHandle.containsKey(h)).toList();
        Map<String, User> resolved = toResolve.isEmpty() ? Map.of() : users.findMentionable(toResolve).stream()
                .collect(Collectors.toMap(User::getUsername, u -> u, (a, b) -> a));
        for (String handle : toResolve) {
            User user = resolved.get(handle);
            if (user == null || !blocks.canMention(author, user) || !mentionedIds.add(user.getId())) {
                continue;
            }
            Mention sameUser = existingByUser.get(user.getId());
            if (sameUser != null) {
                sameUser.changeHandle(handle);
                current.add(sameUser);
            } else {
                current.add(mentions.save(factory.create(user, handle)));
                added.add(user);
            }
        }
        existing.stream().filter(m -> !current.contains(m)).forEach(mentions::delete);
        current.sort(Comparator.comparingInt(m -> handles.indexOf(m.getHandle())));
        return new Synced(current, added);
    }

    /** Quem já é avisado deste comentário por outro tipo de notificação: o autor do comentário respondido ou do post. */
    private static @Nullable User alreadyNotifiedAbout(Comment comment) {
        if (comment.getParent() != null) {
            return comment.getParent().getAuthor();
        }
        return comment.getPost() == null ? null : comment.getPost().getAuthor();
    }

    private static <T> List<Long> ids(Collection<T> items, Function<T, Long> id) {
        return items.stream().map(id).toList();
    }

    private static Map<Long, List<MentionResponse>> group(List<Mention> all, Function<Mention, Long> key) {
        Map<Long, List<MentionResponse>> byTarget = new LinkedHashMap<>();
        for (Mention m : all) {
            byTarget.computeIfAbsent(key.apply(m), k -> new ArrayList<>()).add(toResponse(m));
        }
        return byTarget;
    }

    private static List<MentionResponse> toResponses(List<Mention> list) {
        return list.stream().map(MentionService::toResponse).toList();
    }

    private static MentionResponse toResponse(Mention m) {
        return new MentionResponse(m.getHandle(), m.getMentionedUser().getUsername());
    }
}
