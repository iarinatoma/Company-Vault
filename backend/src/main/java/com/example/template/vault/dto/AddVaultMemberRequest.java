package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Adds a user to a vault (or a folder) by e-mail — project owners cannot list users, but they know
 * their colleagues' e-mails. {@code expiresAt} limits the access in time (spec 4.4, e.g. a
 * contractor for 7 days); leave it out for access that does not end.
 */
public record AddVaultMemberRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotNull AccessLevel accessLevel,
        @Nullable @Future Instant expiresAt) {}
