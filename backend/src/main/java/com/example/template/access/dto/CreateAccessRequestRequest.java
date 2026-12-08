package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceType;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Asks for a level on a vault or a folder (spec 4.4). {@code reason} tells the manager why;
 * {@code until} asks for time-limited access — leave it out for access without an end.
 */
public record CreateAccessRequestRequest(
        @NotNull ResourceType resourceType,
        @NotNull UUID resourceId,
        @NotNull AccessLevel accessLevel,
        @Nullable @Size(max = 500) String reason,
        @Nullable @Future Instant until) {}
