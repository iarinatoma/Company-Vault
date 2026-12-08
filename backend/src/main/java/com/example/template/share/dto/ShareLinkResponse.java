package com.example.template.share.dto;

import java.time.Instant;
import java.util.UUID;

/** An existing link of a secret — never its token. */
public record ShareLinkResponse(
        UUID id, Instant createdAt, Instant expiresAt, int maxViews, int viewCount, boolean active) {}