package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A group with access to a vault (or a folder) — every member gets at least this level — and until when. */
public record VaultGroupMemberResponse(UUID groupId, String name, AccessLevel accessLevel, @Nullable Instant expiresAt) {}
