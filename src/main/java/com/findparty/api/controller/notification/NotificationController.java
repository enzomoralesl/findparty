package com.findparty.api.controller.notification;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.notification.NotificationResponse;
import com.findparty.api.dto.response.notification.UnreadCountResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.notification.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
@Tag(name = "Notificações")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "Minhas notificações, mais recentes primeiro; unread=true traz só as não lidas")
    public PageResponse<NotificationResponse> list(@CurrentUser AuthenticatedUser me,
                                                   @RequestParam(defaultValue = "false") Boolean unread,
                                                   @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return notificationService.list(me, unread, page.toPageable());
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Quantidade de notificações não lidas")
    public UnreadCountResponse unreadCount(@CurrentUser AuthenticatedUser me) {
        return notificationService.unreadCount(me);
    }

    @PostMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Marca uma notificação como lida")
    public void markRead(@PathVariable Long notificationId, @CurrentUser AuthenticatedUser me) {
        notificationService.markRead(me, notificationId);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Marca todas como lidas")
    public void markAllRead(@CurrentUser AuthenticatedUser me) {
        notificationService.markAllRead(me);
    }
}
