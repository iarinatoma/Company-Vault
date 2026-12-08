package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A group with a grant on a resource, its level, when it ends (null: never) and, for a temporary
 * upgrade, the level it gets back afterwards — the group half of "who has access?".
 */
public record ResourceGroupMember(
        UUID groupId, AccessLevel level, @Nullable Instant expiresAt, @Nullable AccessLevel thenLevel) {}
