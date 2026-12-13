package com.findparty.api.service.feed;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import com.findparty.api.dto.response.feed.ActivityResponse;
import com.findparty.api.dto.response.feed.FeedResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.mapper.ActivityMapper;
import com.findparty.api.model.feed.Activity;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.feed.ActivityRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.party.PartySearchService;
import com.findparty.api.service.user.CurrentUserService;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Feed (fan-out on read) da atividade de quem eu sigo, com paginação por cursor (createdAt, id). Quando a
 * primeira página vem vazia, devolve como sugestão as festas em alta na cidade do usuário.
 */
@Service
public class FeedService {

    static final int MAX_SIZE = 50;
    static final int SUGGESTIONS = 10;

    private final ActivityRepository activities;
    private final PartySearchService partySearch;
    private final CurrentUserService currentUser;
    private final ActivityMapper mapper;

    public FeedService(ActivityRepository activities, PartySearchService partySearch, CurrentUserService currentUser,
                       ActivityMapper mapper) {
        this.activities = activities;
        this.partySearch = partySearch;
        this.currentUser = currentUser;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public FeedResponse feed(AuthenticatedUser principal, @Nullable String cursor, int size) {
        User me = currentUser.require(principal);
        int pageSize = Math.clamp(size, 1, MAX_SIZE);
        boolean firstPage = cursor == null || cursor.isBlank();
        Cursor c = firstPage ? Cursor.START : Cursor.decode(cursor);
        // busca 1 a mais para saber se há próxima página
        List<Activity> rows = activities.findFeedPage(me.getId(), c.at(), c.id(), Limit.of(pageSize + 1));
        boolean hasNext = rows.size() > pageSize;
        List<Activity> page = hasNext ? rows.subList(0, pageSize) : rows;
        String next = hasNext ? new Cursor(page.getLast().getCreatedAt(), page.getLast().getId()).encode() : null;
        List<ActivityResponse> content = page.stream().map(mapper::toResponse).toList();
        List<PartySummaryResponse> suggestions = firstPage && content.isEmpty()
                ? partySearch.trendingNear(me.getCity(), SUGGESTIONS)
                : List.of();
        return new FeedResponse(content, next, hasNext, suggestions);
    }

    record Cursor(Instant at, Long id) {

        static final Cursor START = new Cursor(Instant.parse("9999-12-31T23:59:59Z"), Long.MAX_VALUE);

        String encode() {
            String raw = at.toString() + "|" + id;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String value) {
            try {
                String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
                int sep = raw.indexOf('|');
                return new Cursor(Instant.parse(raw.substring(0, sep)), Long.parseLong(raw.substring(sep + 1)));
            } catch (RuntimeException e) {
                throw new BadRequestException("invalid-cursor", "Cursor inválido");
            }
        }
    }
}
