package com.example.template.vault.dto;

import com.example.template.vault.model.ProjectCreationRequestStatus;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record ProjectCreationRequestResponse(
        UUID id,
        UUID requesterId,
        String requesterEmail,
        String name,
        @Nullable String description,
        @Nullable String reason,
        ProjectCreationRequestStatus status,
        Instant createdAt,
        @Nullable Instant decidedAt,
        @Nullable UUID createdVaultId) {}