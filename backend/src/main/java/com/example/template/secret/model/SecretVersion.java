package com.example.template.secret.model;

import com.example.template.shared.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

/**
 * An earlier content of a secret, saved right before an edit replaced it. The value and the
 * fields stay encrypted with the vault's data key, exactly as they were stored in the secret.
 * The folder is not part of a version: restoring one never moves the secret or changes who can
 * see it.
 */
@Entity
@Table(name = "secret_versions")
@Getter
@Setter
@NoArgsConstructor
public class SecretVersion extends BaseEntity {

    @Column(name = "secret_id", nullable = false)
    private UUID secretId;

    /** 1 for the oldest version of a secret, then 2, 3, ... */
    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SecretType type;

    @Column(length = 1000)
    private @Nullable String description;

    @Column(name = "tags")
    private @Nullable String tags;

    @Column(name = "expires_at")
    private @Nullable Instant expiresAt;

    /** Base64 of nonce || ciphertext || tag, encrypted with the vault's data key — never logged. */
    @Column(name = "encrypted_value", nullable = false)
    private String encryptedValue;

    @Column(name = "encrypted_fields")
    private @Nullable String encryptedFields;

    /** When the secret was saved with this content. */
    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    /** Who saved the secret with this content. */
    @Column(name = "changed_by")
    private @Nullable UUID changedBy;

    /** The content the secret has right now; it gets its number when it is saved. */
    public static SecretVersion snapshotOf(Secret secret) {
        var version = new SecretVersion();
        version.setSecretId(secret.requireId());
        version.setName(secret.getName());
        version.setType(secret.getType());
        version.setDescription(secret.getDescription());
        version.setTags(secret.getTags());
        version.setExpiresAt(secret.getExpiresAt());
        version.setEncryptedValue(secret.getEncryptedValue());
        version.setEncryptedFields(secret.getEncryptedFields());
        version.setChangedAt(Objects.requireNonNull(secret.getUpdatedAt()));
        version.setChangedBy(secret.getUpdatedBy());
        return version;
    }

    /** Whether the secret still has exactly this content (an edit that changed nothing). */
    public boolean sameContentAs(Secret secret) {
        return name.equals(secret.getName())
                && type == secret.getType()
                && Objects.equals(description, secret.getDescription())
                && Objects.equals(tags, secret.getTags())
                && Objects.equals(expiresAt, secret.getExpiresAt())
                && encryptedValue.equals(secret.getEncryptedValue())
                && Objects.equals(encryptedFields, secret.getEncryptedFields());
    }

    /** Puts this content back into the secret; its folder and its access stay as they are. */
    public void copyInto(Secret secret) {
        secret.setName(name);
        secret.setType(type);
        secret.setDescription(description);
        secret.setTags(tags);
        secret.setExpiresAt(expiresAt);
        secret.setEncryptedValue(encryptedValue);
        secret.setEncryptedFields(encryptedFields);
    }
}