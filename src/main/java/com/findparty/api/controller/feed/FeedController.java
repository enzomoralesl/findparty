package com.findparty.api.controller.feed;

import com.findparty.api.dto.response.common.CursorPageResponse;
import com.findparty.api.dto.response.feed.ActivityResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.feed.FeedService;
import com.findparty.api.service.user.CurrentUserService;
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
    private final CurrentUserService currentUser;

    public FeedController(FeedService feedService, CurrentUserService currentUser) {
        this.feedService = feedService;
        this.currentUser = currentUser;
    }

    @GetMapping
    @Operation(summary = "Atividade de quem eu sigo (paginação por cursor)")
    public CursorPageResponse<ActivityResponse> feed(@CurrentUser AuthenticatedUser me,
                                                     @RequestParam(required = false) @Nullable String cursor,
                                                     @RequestParam(defaultValue = "20") int size) {
        return feedService.feed(currentUser.require(me), cursor, size);
    }
}
