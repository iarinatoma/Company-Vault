package com.example.template.audit.model;

import com.example.template.shared.model.BaseEntity;
import com.example.template.shared.security.ResourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * An immutable audit record. Rows are inserted once and are never edited or removed by application
 * code. A database trigger provides the same guarantee against direct SQL updates and deletes.
 */
@Entity
@Table(name = "audit_events")
@Getter
@NoArgsConstructor
public class AuditEvent extends BaseEntity {

    @Column(name = "actor_id")
    private @Nullable UUID actorId;

    @Column(name = "actor_email", length = 320)
    private @Nullable String actorEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", length = 32)
    private @Nullable ResourceType targetType;

    @Column(name = "target_id")
    private @Nullable UUID targetId;

    @Column(name = "project_id")
    private @Nullable UUID projectId;

    @Column(name = "ip_address", length = 45)
    private @Nullable String ipAddress;

    @Column(name = "user_agent", length = 500)
    private @Nullable String userAgent;

    @Column(length = 4000)
    private @Nullable String details;

    public AuditEvent(
            @Nullable UUID actorId,
            @Nullable String actorEmail,
            AuditAction action,
            @Nullable ResourceType targetType,
            @Nullable UUID targetId,
            @Nullable UUID projectId,
            AuditAction action,
            @Nullable ResourceType targetType,
            @Nullable UUID targetId,
            @Nullable String ipAddress,
            @Nullable String userAgent,
            @Nullable String details) {
        this.actorId = actorId;
        this.actorEmail = actorEmail;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.projectId = projectId;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.details = details;
    }
}
