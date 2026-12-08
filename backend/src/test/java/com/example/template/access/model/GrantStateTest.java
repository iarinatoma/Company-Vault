package com.example.template.access.model;

import static com.example.template.shared.security.AccessLevel.MANAGE;
import static com.example.template.shared.security.AccessLevel.READ;
import static com.example.template.shared.security.AccessLevel.WRITE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("GrantState — time limits and temporary upgrades")
class GrantStateTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final Instant DAY_15 = Instant.parse("2026-12-15T22:59:59Z");
    private static final Instant DAY_20 = Instant.parse("2026-12-20T22:59:59Z");

    private static final GrantState READ_FOREVER = new GrantState(READ, null, null, null);

    @Test
    @DisplayName("WRITE until the 15th on top of READ falls back to READ without end")
    void upgradeOnPermanentBase_fallsBackToIt() {
        var state = GrantState.next(READ_FOREVER, WRITE, DAY_15, NOW);

        assertThat(state).isEqualTo(new GrantState(WRITE, DAY_15, READ, null));
        assertThat(state.levelAt(NOW)).isEqualTo(WRITE);
        assertThat(state.levelAt(DAY_15.plus(Duration.ofMinutes(1)))).isEqualTo(READ);
    }

    @Test
    @DisplayName("a contractor's base keeps its own end: WRITE until 15, READ until 20, then nothing")
    void upgradeOnTimeLimitedBase_keepsTheBaseEnd() {
        var contractor = new GrantState(READ, DAY_20, null, null);

        var state = GrantState.next(contractor, WRITE, DAY_15, NOW);

        assertThat(state.levelAt(NOW)).isEqualTo(WRITE);
        assertThat(state.levelAt(DAY_15.plus(Duration.ofDays(1)))).isEqualTo(READ);
        assertThat(state.levelAt(DAY_20.plus(Duration.ofMinutes(1)))).isNull();
    }

    @Test
    @DisplayName("moving the end of a running upgrade keeps the base")
    void newDateForRunningUpgrade_keepsBase() {
        var upgrade = new GrantState(WRITE, DAY_15, READ, null);

        assertThat(GrantState.next(upgrade, WRITE, DAY_20, NOW)).isEqualTo(new GrantState(WRITE, DAY_20, READ, null));
    }

    @Test
    @DisplayName("going back to the base level ends the upgrade now and keeps the base")
    void backToBaseLevel_endsTheUpgrade() {
        var upgrade = new GrantState(WRITE, DAY_15, READ, null);

        assertThat(GrantState.next(upgrade, READ, DAY_15, NOW)).isEqualTo(READ_FOREVER);
    }

    @Test
    @DisplayName("no end date makes the level permanent and drops any base")
    void noEndDate_isPermanent() {
        var upgrade = new GrantState(WRITE, DAY_15, READ, null);

        assertThat(GrantState.next(upgrade, WRITE, null, NOW)).isEqualTo(new GrantState(WRITE, null, null, null));
    }

    @Test
    @DisplayName("an end date on the same level is a plain time limit: then nothing")
    void sameLevelWithDate_isPlainTimeLimit() {
        var state = GrantState.next(READ_FOREVER, READ, DAY_15, NOW);

        assertThat(state).isEqualTo(new GrantState(READ, DAY_15, null, null));
        assertThat(state.levelAt(DAY_20)).isNull();
    }

    @Test
    @DisplayName("a new upgrade over a running one replaces it and keeps the same base")
    void upgradeOverUpgrade_keepsTheBase() {
        var upgrade = new GrantState(WRITE, DAY_15, READ, null);

        assertThat(GrantState.next(upgrade, MANAGE, DAY_20, NOW)).isEqualTo(new GrantState(MANAGE, DAY_20, READ, null));
    }

    @Test
    @DisplayName("new access with an end date simply ends")
    void newAccessWithDate_ends() {
        var state = GrantState.next(null, READ, DAY_15, NOW);

        assertThat(state).isEqualTo(new GrantState(READ, DAY_15, null, null));
    }
}
