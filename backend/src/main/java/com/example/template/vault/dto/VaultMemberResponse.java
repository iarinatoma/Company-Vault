package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A member of a vault (or a folder): who they are, what they may do there and until when (null: no end). */
public record VaultMemberResponse(UUID userId, String email, AccessLevel accessLevel, @Nullable Instant expiresAt) {}
