package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A member of a vault (or a folder): who they are, what they may do there, until when (null: no
 * end) and, for a temporary upgrade, what they have again afterwards ({@code thenLevel}).
 */
public record VaultMemberResponse(
        UUID userId,
        String email,
        AccessLevel accessLevel,
        @Nullable Instant expiresAt,
        @Nullable AccessLevel thenLevel) {}
