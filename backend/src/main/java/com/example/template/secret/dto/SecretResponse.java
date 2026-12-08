package com.example.template.secret.dto;

import com.example.template.secret.model.SecretType;
import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A secret's metadata — never its value (spec 4.3: masked by default; the value needs an explicit
 * reveal) — and the caller's own level on it, so the frontend shows only what they may do.
 */
public record SecretResponse(
        UUID id,
        UUID vaultId,
        @Nullable UUID folderId,
        String name,
        SecretType type,
        @Nullable String description,
        List<String> tags,
        @Nullable Instant expiresAt,
        @Nullable String ownerEmail,
        @Nullable String updatedByEmail,
        Instant createdAt,
        Instant updatedAt,
        AccessLevel accessLevel) {}