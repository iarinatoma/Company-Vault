package com.example.template.audit.api;

import com.example.template.audit.dto.AuditEventResponse;
import com.example.template.audit.service.AuditEventService;
import com.example.template.shared.security.AuthPrincipal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v{version}/audit-events")
public class AuditEventController {

    private final AuditEventService auditEvents;

    public AuditEventController(AuditEventService auditEvents) {
        this.auditEvents = auditEvents;
    }

    @GetMapping(version = "1")
    @PreAuthorize("hasAnyRole('AUDITOR', 'ADMINISTRATOR')")
    public PagedModel<AuditEventResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) @Nullable UUID actorId,
            @RequestParam(required = false) @Nullable String actorEmail,
            @RequestParam(required = false) @Nullable UUID projectId,
            @RequestParam(required = false) @Nullable String action,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            Pageable pageable) {
        return auditEvents.list(principal, actorId, actorEmail, projectId, action, from, to, pageable);
    }

    @GetMapping(path = "/export", version = "1", produces = "text/csv")
    @PreAuthorize("hasAnyRole('AUDITOR', 'ADMINISTRATOR')")
    public ResponseEntity<byte[]> export(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(required = false) @Nullable UUID actorId,
            @RequestParam(required = false) @Nullable String actorEmail,
            @RequestParam(required = false) @Nullable UUID projectId,
            @RequestParam(required = false) @Nullable String action,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to) {
        byte[] content = auditEvents.exportCsv(principal, actorId, actorEmail, projectId, action, from, to)
                .getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-events.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(content);
    }
}
