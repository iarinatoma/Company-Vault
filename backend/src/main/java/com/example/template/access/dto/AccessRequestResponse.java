package com.example.template.access.dto;

import com.example.template.access.model.AccessRequestStatus;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceType;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One access request as both sides see it: who asks, for which vault (and folder, if any), which
 * level, why and until when — and where it stands.
 */
public record AccessRequestResponse(
        UUID id,
        UUID requesterId,
        String requesterEmail,
        ResourceType resourceType,
        UUID resourceId,
        UUID vaultId,
        String vaultName,
        @Nullable String folderName,
        AccessLevel accessLevel,
        @Nullable String reason,
        @Nullable Instant until,
        AccessRequestStatus status,
        Instant createdAt,
        @Nullable Instant decidedAt) {}
