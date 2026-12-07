package com.example.template.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Rename a group and change its description; an empty description removes it. */
public record UpdateGroupRequest(
        @NotBlank @Size(max = 100) String name, @Size(max = 500) @Nullable String description) {}