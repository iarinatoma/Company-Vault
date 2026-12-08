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
 * A user's request for a level on a vault or a folder (spec 4.4, optional: "a user asks for access,
 * the owner approves or denies it"). Approving it creates the grant through {@code AccessControl}.
 * {@code vaultId} is the vault itself or the folder's vault, so a vault page can list every
 * request that concerns it.
 */
@Entity
@Table(name = "access_requests")
@Getter
@Setter
@NoArgsConstructor
public class AccessRequest extends BaseEntity {

    @Column(name = "requester_id", nullable = false)
    private UUID requesterId;

    @Column(name = "vault_id", nullable = false)
    private UUID vaultId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 32)
    private ResourceType resourceType;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "access_level", nullable = false, length = 16)
    private AccessLevel accessLevel;

    @Column(name = "reason", length = 500)
    private @Nullable String reason;

    /** The end of the requested access; null asks for access without an end. */
    @Column(name = "requested_until")
    private @Nullable Instant requestedUntil;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private AccessRequestStatus status;

    @Column(name = "decided_by")
    private @Nullable UUID decidedBy;

    @Column(name = "decided_at")
    private @Nullable Instant decidedAt;
}
