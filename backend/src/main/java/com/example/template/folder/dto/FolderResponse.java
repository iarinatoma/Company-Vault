package com.example.template.folder.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A folder, with the caller's own level on it (inherited from the vault unless overridden). */
public record FolderResponse(
        UUID id,
        UUID vaultId,
        String name,
        long secretCount,
        @Nullable String createdByEmail,
        Instant createdAt,
        Instant updatedAt,
        AccessLevel accessLevel) {}