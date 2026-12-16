package com.example.template.secret.dto;

import com.example.template.secret.model.SecretType;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A secret in the trash of a vault — metadata only, never its value. {@code purgeAt} is when it
 * will be deleted for good unless someone restores it first.
 */
public record TrashedSecretResponse(
        UUID id,
        UUID vaultId,
        @Nullable UUID folderId,
        String name,
        SecretType type,
        @Nullable String deletedByEmail,
        Instant deletedAt,
        Instant purgeAt) {}