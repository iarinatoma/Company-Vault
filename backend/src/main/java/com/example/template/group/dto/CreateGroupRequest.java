package com.example.template.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record CreateGroupRequest(
        @NotBlank @Size(max = 100) String name, @Size(max = 500) @Nullable String description) {}