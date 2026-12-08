package com.example.template.audit.dto;

import com.example.template.audit.model.AuditAction;
import com.example.template.shared.security.ResourceType;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record AuditEventResponse(
        UUID id,
        Instant at,
        @Nullable UUID actorId,
        @Nullable String actorEmail,
        AuditAction action,
        @Nullable ResourceType targetType,
        @Nullable UUID targetId,
        @Nullable UUID projectId,
        @Nullable String ipAddress,
        @Nullable String userAgent,
        @Nullable String details) {}
