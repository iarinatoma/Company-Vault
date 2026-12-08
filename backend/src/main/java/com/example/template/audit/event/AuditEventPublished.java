package com.example.template.audit.event;

import com.example.template.audit.model.AuditAction;
import com.example.template.shared.security.ResourceType;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record AuditEventPublished(
        @Nullable UUID actorId,
        AuditAction action,
        @Nullable ResourceType targetType,
        @Nullable UUID targetId,
        @Nullable String ipAddress,
        @Nullable String userAgent,
        @Nullable String details) {}
