package com.example.template.vault.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record CreateProjectCreationRequestRequest(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) @Nullable String description,
        @Size(max = 500) @Nullable String reason) {}