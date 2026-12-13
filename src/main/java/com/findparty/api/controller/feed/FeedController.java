package com.findparty.api.controller.feed;

import com.findparty.api.dto.response.feed.FeedResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.feed.FeedService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/feed")
@Tag(name = "Feed")
public class FeedController {

    private final FeedService feedService;

    public FeedController(FeedService feedService) {
        this.feedService = feedService;
    }

    @GetMapping
    @Operation(summary = "Atividade de quem eu sigo (paginação por cursor); vazio traz sugestões em alta")
    public FeedResponse feed(@CurrentUser AuthenticatedUser me,
                             @RequestParam(required = false) @Nullable String cursor,
                             @RequestParam(defaultValue = "20") Integer size) {
        return feedService.feed(me, cursor, size);
    }
}
