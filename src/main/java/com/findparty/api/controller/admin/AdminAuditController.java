package com.findparty.api.controller.admin;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.audit.AuditEntryResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.service.audit.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/audit-log")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminAuditController {

    private final AuditService auditService;

    public AdminAuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @Operation(summary = "Trilha de auditoria da moderação, mais recente primeiro",
            description = "Filtros opcionais: action e targetType (USER, PARTY, COMMENT, POST, RATING, SYNC).")
    public PageResponse<AuditEntryResponse> list(@RequestParam(required = false) @Nullable ModerationActionType action,
                                                 @RequestParam(required = false) @Nullable String targetType,
                                                 @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return auditService.list(action, targetType, page.toPageable());
    }
}
