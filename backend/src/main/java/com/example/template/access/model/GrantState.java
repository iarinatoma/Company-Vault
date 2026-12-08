package com.example.template.access.model;

import com.example.template.shared.security.AccessLevel;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What one stored grant gives (spec 4.4: time-limited access, "temporary elevation"): a level until
 * {@code expiresAt} (null: no end) and, for a temporary upgrade, the base it falls back to
 * afterwards — itself with its own end ({@code fallbackExpiresAt}, null: no end).
 *
 * <p>Example: READ without end, then WRITE until the 15th → {@code WRITE until 15, then READ}: on
 * the 16th the user has READ again. A contractor with READ until the 20th who gets WRITE until the
 * 15th has WRITE until the 15th, READ until the 20th and nothing after.
 */
public record GrantState(
        AccessLevel level,
        @Nullable Instant expiresAt,
        @Nullable AccessLevel fallbackLevel,
        @Nullable Instant fallbackExpiresAt) {

    /** The level the grant gives at {@code now}: the upgrade while it lasts, then its base while that lasts. */
    public @Nullable AccessLevel levelAt(Instant now) {
        var current = currentAt(now);
        return current == null ? null : current.level();
    }

    /**
     * The part that counts at {@code now} as a grant of its own: the whole state while the upgrade
     * lasts, then just the base, then nothing.
     */
    public @Nullable GrantState currentAt(Instant now) {
        if (counts(expiresAt, now)) {
            return this;
        }
        if (fallbackLevel != null && counts(fallbackExpiresAt, now)) {
            return new GrantState(fallbackLevel, fallbackExpiresAt, null, null);
        }
        return null;
    }

    /**
     * The state after someone sets {@code level} until {@code expiresAt} on a resource where the
     * grant was {@code old} (null: none):
     * <ul>
     *   <li>no end date → exactly that level, permanently (a time limit or an upgrade is dropped);</li>
     *   <li>higher than the base, with an end date → a temporary upgrade on top of the base;</li>
     *   <li>back to the base level while an upgrade runs → the upgrade ends now, the base stays;</li>
     *   <li>otherwise → that level until that date, and then nothing.</li>
     * </ul>
     * The base is what lies under a running upgrade, or the old grant itself.
     */
    public static GrantState next(
            @Nullable GrantState old, AccessLevel level, @Nullable Instant expiresAt, Instant now) {
        if (expiresAt == null) {
            return new GrantState(level, null, null, null);
        }
        var current = old == null ? null : old.currentAt(now);
        boolean upgradeRunning = current != null && current.fallbackLevel() != null;
        var base = current == null
                ? null
                : upgradeRunning
                        ? new GrantState(current.fallbackLevel(), current.fallbackExpiresAt(), null, null)
                        : current;
        if (base != null && level.compareTo(base.level()) > 0) {
            return new GrantState(level, expiresAt, base.level(), base.expiresAt());
        }
        if (base != null && upgradeRunning && level == base.level()) {
            return base;
        }
        return new GrantState(level, expiresAt, null, null);
    }

    private static boolean counts(@Nullable Instant end, Instant now) {
        return end == null || end.isAfter(now);
    }
}
