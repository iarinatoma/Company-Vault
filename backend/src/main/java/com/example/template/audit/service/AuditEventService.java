package com.example.template.audit.service;

import com.example.template.audit.dto.AuditEventResponse;
import com.example.template.audit.model.AuditAction;
import com.example.template.audit.model.AuditEvent;
import com.example.template.audit.repository.AuditEventRepository;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.Role;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditEventService {

    private final AuditEventRepository auditEvents;

    public AuditEventService(AuditEventRepository auditEvents) {
        this.auditEvents = auditEvents;
    }

    @Transactional(readOnly = true)
    public PagedModel<AuditEventResponse> list(
            AuthPrincipal principal,
            @Nullable UUID actorId,
            @Nullable String actorEmail,
            @Nullable UUID projectId,
            @Nullable String action,
            @Nullable Instant from,
            @Nullable Instant to,
            Pageable pageable) {
        requireAuditor(principal);
        AuditAction typedAction = parseAction(action);
        var page = auditEvents.filtered(actorId, actorEmail, projectId, typedAction, from, to, pageable)
                .map(this::toResponse);
        return new PagedModel<>(page);
    }

    @Transactional(readOnly = true)
    public String exportCsv(
            AuthPrincipal principal,
            @Nullable UUID actorId,
            @Nullable String actorEmail,
            @Nullable UUID projectId,
            @Nullable String action,
            @Nullable Instant from,
            @Nullable Instant to) {
        requireAuditor(principal);
        var rows = auditEvents.filteredList(actorId, actorEmail, projectId, parseAction(action), from, to);
        var csv = new StringBuilder("id,at,actorId,actorEmail,action,targetType,targetId,projectId,ipAddress,userAgent,details\n");
        for (AuditEvent event : rows) {
            csv.append(toCsvRow(event));
        }
        return csv.toString();
    }

    private void requireAuditor(AuthPrincipal principal) {
        if (principal.role() != Role.AUDITOR && principal.role() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    private static @Nullable AuditAction parseAction(@Nullable String action) {
        if (action == null || action.isBlank()) {
            return null;
        }
        try {
            return AuditAction.valueOf(action.strip().toUpperCase());
        } catch (IllegalArgumentException _) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Unknown audit action");
        }
    }

    private AuditEventResponse toResponse(AuditEvent event) {
        return new AuditEventResponse(
                event.requireId(),
                event.getCreatedAt(),
                event.getActorId(),
                event.getActorEmail(),
                event.getAction(),
                event.getTargetType(),
                event.getTargetId(),
                event.getProjectId(),
                event.getIpAddress(),
                event.getUserAgent(),
                event.getDetails());
    }

    private static String toCsvRow(AuditEvent event) {
        return String.join(",",
                csv(event.requireId()),
                csv(event.getCreatedAt()),
                csv(event.getActorId()),
                csv(event.getActorEmail()),
                csv(event.getAction()),
                csv(event.getTargetType()),
                csv(event.getTargetId()),
                csv(event.getProjectId()),
                csv(event.getIpAddress()),
                csv(event.getUserAgent()),
                csv(event.getDetails())) + "\n";
    }

    private static String csv(@Nullable Object value) {
        if (value == null) {
            return "\"\"";
        }
        return "\"" + value.toString()
                .replace("\"", "\"\"")
                .replace("\r", " ")
                .replace("\n", " ") + "\"";
    }
}
