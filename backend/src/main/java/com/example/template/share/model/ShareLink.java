package com.example.template.share.model;

import com.example.template.shared.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

/**
 * A one-time share link for one secret (spec 4.4): it opens at most {@code maxViews} times and
 * only until {@code expiresAt}. The random token is never stored — only its SHA-256 hash.
 */
@Entity
@Table(name = "share_links")
@Getter
@Setter
@NoArgsConstructor
public class ShareLink extends BaseEntity {

    @Column(name = "secret_id", nullable = false)
    private UUID secretId;

    /** Hex SHA-256 of the token; the token itself only ever exists in the creator's link. */
    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "max_views", nullable = false)
    private int maxViews;

    @Column(name = "view_count", nullable = false)
    private int viewCount;

    @Column(name = "created_by")
    private @Nullable UUID createdBy;

    /** Still opens: not expired and not all views used. */
    public boolean isActiveAt(Instant now) {
        return viewCount < maxViews && expiresAt.isAfter(now);
    }
}