package com.example.template.access.model;

import com.example.template.shared.model.BaseEntity;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

/**
 * One group's access level on one resource (spec 4.4: access for a user or a group). Every
 * member of the group gets at least this level. At most one row per group and resource.
 */
@Entity
@Table(name = "group_access_grants")
@Getter
@Setter
@NoArgsConstructor
public class GroupAccessGrant extends BaseEntity {

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 32)
    private ResourceType resourceType;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "access_level", nullable = false, length = 16)
    private AccessLevel accessLevel;

    /** When the grant ends (spec 4.4: time-limited access); null means it never ends. */
    @Column(name = "expires_at")
    private @Nullable Instant expiresAt;

    /** For a temporary upgrade: the level to fall back to when {@code expiresAt} has passed; null otherwise. */
    @Enumerated(EnumType.STRING)
    @Column(name = "fallback_level", length = 16)
    private @Nullable AccessLevel fallbackLevel;

    /** When the fallback level ends in turn; null means it never ends. */
    @Column(name = "fallback_expires_at")
    private @Nullable Instant fallbackExpiresAt;

    /** Level, end and fallback as one value — see {@link GrantState}. */
    public GrantState state() {
        return new GrantState(accessLevel, expiresAt, fallbackLevel, fallbackExpiresAt);
    }

    /** Stores a new level, end and fallback. */
    public void apply(GrantState state) {
        accessLevel = state.level();
        expiresAt = state.expiresAt();
        fallbackLevel = state.fallbackLevel();
        fallbackExpiresAt = state.fallbackExpiresAt();
    }
}
