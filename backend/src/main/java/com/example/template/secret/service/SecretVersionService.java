package com.example.template.secret.service;

import com.example.template.access.service.AccessControl;
import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.dto.SecretValueResponse;
import com.example.template.secret.dto.SecretVersionResponse;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretVersion;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.repository.SecretVersionRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.model.Vault;
import com.example.template.vault.repository.VaultRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The version history of a secret. {@link SecretService#update} saves the previous content before
 * every edit that changes it; here the versions are listed and opened (READ on the secret, like the
 * secret itself) and restored (WRITE on the secret). Restoring copies the old content back and
 * keeps the current one as a new version, so a restore can be undone like any other edit.
 */
@Service
public class SecretVersionService {

    private static final Logger log = LoggerFactory.getLogger(SecretVersionService.class);

    private final SecretRepository secretRepository;
    private final SecretVersionRepository secretVersionRepository;
    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final EnvelopeEncryption envelopeEncryption;
    private final AuditEventPublisher auditEvents;

    public SecretVersionService(
            SecretRepository secretRepository,
            SecretVersionRepository secretVersionRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            AuditEventPublisher auditEvents) {
        this.secretRepository = secretRepository;
        this.secretVersionRepository = secretVersionRepository;
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.envelopeEncryption = envelopeEncryption;
        this.auditEvents = auditEvents;
    }

    /** The earlier versions of a secret, newest first — metadata only, never values. */
    @Transactional(readOnly = true)
    public List<SecretVersionResponse> list(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        requireOnSecret(principal, vaultId, secretId, AccessLevel.READ);
        var versions = secretVersionRepository.findAllBySecretIdOrderByVersionNumberDesc(secretId);
        var emails = emailsOf(versions);
        return versions.stream().map(version -> toResponse(version, emails)).toList();
    }

    /** Decrypts the value and fields of one earlier version on explicit request, like a reveal. */
    @Transactional(readOnly = true)
    public SecretValueResponse reveal(AuthPrincipal principal, UUID vaultId, UUID secretId, UUID versionId) {
        requireOnSecret(principal, vaultId, secretId, AccessLevel.READ);
        var version = findVersion(secretId, versionId);
        var vault = new ResourceRef(ResourceType.VAULT, vaultId);
        log.info(
                "Version {} of secret {} in vault {} revealed by {}",
                version.getVersionNumber(),
                secretId,
                vaultId,
                principal.userId());
        String value = envelopeEncryption.decrypt(vault, version.getEncryptedValue());
        String encryptedFields = version.getEncryptedFields();
        SecretFields fields = encryptedFields == null
                ? SecretFields.EMPTY
                : SecretFieldsJson.read(envelopeEncryption.decrypt(vault, encryptedFields));
        publish(principal, AuditAction.SECRET_VIEWED, secretId, vaultId,
                "version " + version.getVersionNumber() + " viewed");
        return new SecretValueResponse(value, fields);
    }

    /**
     * Copies an earlier version back into the secret; the current content becomes the newest
     * version. The folder and the access of the secret stay as they are. Restoring a version the
     * secret already matches changes nothing.
     */
    @Transactional
    public void restore(AuthPrincipal principal, UUID vaultId, UUID secretId, UUID versionId) {
        var secret = requireOnSecret(principal, vaultId, secretId, AccessLevel.WRITE);
        requireNotArchived(vaultId);
        var version = findVersion(secretId, versionId);

        var current = SecretVersion.snapshotOf(secret);
        version.copyInto(secret);
        if (current.sameContentAs(secret)) {
            return;
        }
        current.setVersionNumber(secretVersionRepository.findLatestVersionNumber(secretId) + 1);
        secretVersionRepository.save(current);
        secret.setUpdatedBy(principal.userId());
        secretRepository.saveAndFlush(secret);
        log.info(
                "Secret {} in vault {} restored to version {} by {}",
                secretId,
                vaultId,
                version.getVersionNumber(),
                principal.userId());
        publish(principal, AuditAction.SECRET_UPDATED, secretId, vaultId,
                "restored version " + version.getVersionNumber());
    }

    private void publish(AuthPrincipal principal, AuditAction action, UUID secretId, UUID vaultId, String details) {
        auditEvents.publish(
                principal.userId(), principal.email(), action, ResourceType.SECRET, secretId, vaultId, details);
    }

    /** The caller must be able to enter the vault and needs {@code level} on the (live) secret. */
    private Secret requireOnSecret(AuthPrincipal principal, UUID vaultId, UUID secretId, AccessLevel level) {
        accessControl.requireEntry(principal, vaultId);
        var secret = secretRepository
                .findByIdAndVaultId(secretId, vaultId)
                .orElseThrow(() -> new ApiException(ErrorCode.SECRET_NOT_FOUND));
        accessControl.require(principal, new ResourceRef(ResourceType.SECRET, secretId), level);
        return secret;
    }

    private SecretVersion findVersion(UUID secretId, UUID versionId) {
        return secretVersionRepository
                .findByIdAndSecretId(versionId, secretId)
                .orElseThrow(() -> new ApiException(ErrorCode.SECRET_VERSION_NOT_FOUND));
    }

    /** An archived vault is read-only (and an unknown one is not found). */
    private void requireNotArchived(UUID vaultId) {
        boolean archived = vaultRepository
                .findById(vaultId)
                .map(Vault::isArchived)
                .orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        if (archived) {
            throw new ApiException(ErrorCode.VAULT_ARCHIVED);
        }
    }

    private Map<UUID, String> emailsOf(List<SecretVersion> versions) {
        var ids = versions.stream()
                .map(SecretVersion::getChangedBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
    }

    private static SecretVersionResponse toResponse(SecretVersion version, Map<UUID, String> emails) {
        UUID changedBy = version.getChangedBy();
        return new SecretVersionResponse(
                version.requireId(),
                version.getVersionNumber(),
                version.getName(),
                version.getType(),
                version.getDescription(),
                SecretService.parseTags(version.getTags()),
                version.getExpiresAt(),
                changedBy == null ? null : emails.get(changedBy),
                version.getChangedAt(),
                Objects.requireNonNull(version.getCreatedAt()));
    }
}