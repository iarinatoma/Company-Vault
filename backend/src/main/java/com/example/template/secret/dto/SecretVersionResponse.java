package com.example.template.secret.dto;

import com.example.template.secret.model.SecretType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An earlier version of a secret — metadata only, never its value. {@code changedAt} and
 * {@code changedByEmail} say when and by whom the secret was saved with this content;
 * {@code replacedAt} is when a later edit replaced it.
 */
public record SecretVersionResponse(
        UUID id,
        int versionNumber,
        String name,
        SecretType type,
        @Nullable String description,
        List<String> tags,
        @Nullable Instant expiresAt,
        @Nullable String changedByEmail,
        Instant changedAt,
        Instant replacedAt) {}