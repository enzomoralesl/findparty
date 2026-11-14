package com.findparty.api.controller.report;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.report.ReportRequest;
import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.report.ReportService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
@Tag(name = "Denúncias")
public class ReportController {

    private final ReportService reportService;
    private final CurrentUserService currentUser;

    public ReportController(ReportService reportService, CurrentUserService currentUser) {
        this.reportService = reportService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Denuncia uma festa, comentário ou post (uma vez por alvo)")
    public ReportResponse create(@CurrentUser AuthenticatedUser me, @Valid @RequestBody ReportRequest request) {
        return reportService.create(currentUser.require(me), request);
    }
}
