package com.example.template.group.dto;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record GroupResponse(
        UUID id,
        String name,
        @Nullable String description,
        long memberCount,
        Instant createdAt,
        Instant updatedAt) {}