package com.example.template.share.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * The new link. {@code token} is returned exactly once — it is not stored and cannot be shown
 * again; the frontend puts it into the URL fragment so it never reaches a server log.
 */
public record ShareLinkCreatedResponse(UUID id, String token, Instant expiresAt, int maxViews) {

    @Override
    public String toString() {
        return "ShareLinkCreatedResponse[id=" + id + ", token=***, expiresAt=" + expiresAt + ", maxViews=" + maxViews
                + "]";
    }
}