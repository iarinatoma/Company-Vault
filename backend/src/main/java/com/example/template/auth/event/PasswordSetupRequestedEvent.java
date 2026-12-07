package com.example.template.auth.event;

import java.time.Instant;
import java.util.UUID;

/** Published when a setup link is issued; the link carries the raw token, like a reset link. */
public record PasswordSetupRequestedEvent(UUID userId, String email, String setupLink, Instant expiresAt) {

    /** Never prints the link — it carries the raw token (Spring logs events at DEBUG). */
    @Override
    public String toString() {
        return "PasswordSetupRequestedEvent[userId=" + userId + ", email=" + email + ", setupLink=***, expiresAt="
                + expiresAt + "]";
    }
}