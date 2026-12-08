package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One user's own level on one resource — a row of "who has access to this?" — when it ends (null:
 * never) and, for a temporary upgrade, the level they get back afterwards (null: none).
 */
public record ResourceMember(
        UUID userId, AccessLevel level, @Nullable Instant expiresAt, @Nullable AccessLevel thenLevel) {}
