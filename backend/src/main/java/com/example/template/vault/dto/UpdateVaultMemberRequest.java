package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Changes the level of a member or a group on a vault (or a folder); NO_ACCESS on a vault removes
 * them. {@code expiresAt} sets when the access ends; leaving it out makes it permanent.
 */
public record UpdateVaultMemberRequest(@NotNull AccessLevel accessLevel, @Nullable @Future Instant expiresAt) {}
