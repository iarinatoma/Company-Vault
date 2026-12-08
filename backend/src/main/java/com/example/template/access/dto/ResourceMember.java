package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One user's stored level on one resource — a row of "who has access to this?" — and when it ends (null: never). */
public record ResourceMember(UUID userId, AccessLevel level, @Nullable Instant expiresAt) {}
