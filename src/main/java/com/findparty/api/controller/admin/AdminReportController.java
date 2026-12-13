package com.findparty.api.controller.admin;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.request.report.ReportDecisionRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.report.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminReportController {

    private final ReportService reportService;

    public AdminReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @Operation(summary = "Fila de moderação (padrão: OPEN, mais antigas primeiro)")
    public PageResponse<ReportResponse> list(@RequestParam(defaultValue = "OPEN") ReportStatus status,
                                             @RequestParam(required = false) @Nullable ReportTargetType targetType,
                                             @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return reportService.list(status, targetType, page.toPageable());
    }

    @PatchMapping("/{reportId}")
    @Operation(summary = "Decide a denúncia (vale para todas as denúncias abertas do mesmo conteúdo)")
    public ReportResponse decide(@PathVariable Long reportId, @CurrentUser AuthenticatedUser me,
                                 @Valid @RequestBody ReportDecisionRequest request) {
        return reportService.decide(me, reportId, request);
    }
}
