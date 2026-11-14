package com.findparty.api.controller.admin;

import java.net.URI;
import java.util.List;

import jakarta.validation.Valid;

import com.findparty.api.config.WebConfig;
import com.findparty.api.dto.request.admin.SyncTriggerRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.sync.SyncRunDetailResponse;
import com.findparty.api.dto.response.sync.SyncRunResponse;
import com.findparty.api.model.sync.SyncRunStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.sync.PartySyncService;
import com.findparty.api.service.sync.SyncRunService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/sync-runs")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminSyncController {

    private final PartySyncService syncService;
    private final SyncRunService runService;
    private final CurrentUserService currentUser;

    public AdminSyncController(PartySyncService syncService, SyncRunService runService, CurrentUserService currentUser) {
        this.syncService = syncService;
        this.runService = runService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @Operation(summary = "Dispara a sincronização manualmente (assíncrona; 202 + Location)")
    public ResponseEntity<List<SyncRunResponse>> trigger(@CurrentUser AuthenticatedUser me,
                                                         @Valid @RequestBody(required = false) @Nullable SyncTriggerRequest request) {
        List<SyncRunResponse> runs = syncService.trigger(currentUser.require(me),
                request == null ? new SyncTriggerRequest(null, null) : request);
        var response = ResponseEntity.accepted();
        if (runs.size() == 1) {
            response.location(URI.create(WebConfig.API_PREFIX + "/admin/sync-runs/" + runs.getFirst().id()));
        }
        return response.body(runs);
    }

    @GetMapping
    @Operation(summary = "Histórico de execuções")
    public PageResponse<SyncRunResponse> list(@RequestParam(required = false) @Nullable String provider,
                                              @RequestParam(required = false) @Nullable SyncRunStatus status,
                                              @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return runService.list(provider, status, pageable);
    }

    @GetMapping("/{runId}")
    @Operation(summary = "Detalhe da execução com os erros registrados")
    public SyncRunDetailResponse get(@PathVariable Long runId) {
        return runService.get(runId);
    }
}
