package com.findparty.api.controller.user;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.user.OrganizerRequestCreate;
import com.findparty.api.dto.response.user.OrganizerRequestResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.OrganizerRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/organizer-requests")
@Tag(name = "Organizadores")
public class OrganizerRequestController {

    private final OrganizerRequestService service;
    private final CurrentUserService currentUser;

    public OrganizerRequestController(OrganizerRequestService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Solicita o papel de ORGANIZER (aprovação por um ADMIN)")
    public OrganizerRequestResponse create(@CurrentUser AuthenticatedUser me,
                                           @Valid @RequestBody OrganizerRequestCreate request) {
        return service.create(currentUser.require(me), request);
    }

    @GetMapping("/me")
    @Operation(summary = "Status da minha última solicitação")
    public OrganizerRequestResponse mine(@CurrentUser AuthenticatedUser me) {
        return service.mine(currentUser.require(me));
    }
}
