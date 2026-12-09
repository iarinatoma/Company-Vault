package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record GrantResourceAccessRequest(
        @NotNull AccessLevel accessLevel,
        @Nullable Instant expiresAt) {}