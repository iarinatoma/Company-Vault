package com.example.template.share.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** How long the link opens (5 minutes to 7 days) and how many times (1 to 10). */
public record CreateShareLinkRequest(
        @Min(5) @Max(10080) int expiresInMinutes, @Min(1) @Max(10) int maxViews) {}