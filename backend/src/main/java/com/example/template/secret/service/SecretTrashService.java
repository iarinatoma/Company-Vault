package com.example.template.secret.service;

import com.example.template.access.service.AccessControl;
import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.secret.dto.TrashedSecretResponse;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.config.TrashProperties;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trash of a vault: deleted secrets wait here for the retention period
 * ({@code app.trash.retention}, default 30 days). A vault manager (MANAGE on the vault) can list
 * them, restore them or delete them for good; afterwards a daily job deletes them for good.
 * Trashed secrets keep their own grants, so a restore brings back the same access; the grants are
 * removed together with the secret. The trash is managed at vault level.
 */
@Service
public class SecretTrashService {

    private static final Logger log = LoggerFactory.getLogger(SecretTrashService.class);

    private final SecretRepository secretRepository;
    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final TrashProperties trashProperties;
    private final AuditEventPublisher auditEvents;

    public SecretTrashService(
            SecretRepository secretRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            TrashProperties trashProperties,
            AuditEventPublisher auditEvents) {
        this.secretRepository = secretRepository;
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.trashProperties = trashProperties;
        this.auditEvents = auditEvents;
    }

    /** The trash of a vault, most recently deleted first — names and dates only, never values. */
    @Transactional(readOnly = true)
    public List<TrashedSecretResponse> list(AuthPrincipal principal, UUID vaultId) {
        requireManage(principal, vaultId);
        var trashed = secretRepository.findTrashByVaultId(vaultId);
        var emails = emailsOf(trashed);
        return trashed.stream().map(secret -> toResponse(secret, emails)).toList();
    }

    /** Puts a secret back where it was (its folder, or the vault root if the folder is gone). */
    @Transactional
    public void restore(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        requireManage(principal, vaultId);
        requireNotArchived(vaultId);
        if (secretRepository.restoreFromTrash(secretId, vaultId, principal.userId(), Instant.now()) == 0) {
            throw new ApiException(ErrorCode.SECRET_NOT_FOUND);
        }
        log.info("Secret {} in vault {} restored from the trash by {}", secretId, vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_UPDATED, secretId, vaultId, "secret restored from the trash");
    }

    /** Deletes a secret of the trash for good, before its retention period ends. */
    @Transactional
    public void deleteForGood(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        requireManage(principal, vaultId);
        requireNotArchived(vaultId);
        if (secretRepository.deleteFromTrash(secretId, vaultId) == 0) {
            throw new ApiException(ErrorCode.SECRET_NOT_FOUND);
        }
        accessControl.revokeAll(secretRef(secretId));
        log.info("Secret {} in vault {} deleted for good from the trash by {}", secretId, vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_DELETED, secretId, vaultId, "secret deleted for good from the trash");
    }

    /** Every night: deletes for good what has been in the trash longer than the retention period. */
    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void deleteExpired() {
        Instant cutoff = Instant.now().minus(trashProperties.retention());
        secretRepository.findIdsTrashedBefore(cutoff).forEach(id -> accessControl.revokeAll(secretRef(id)));
        int removed = secretRepository.deleteTrashedBefore(cutoff);
        if (removed > 0) {
            log.info("Deleted {} secrets for good after their time in the trash", removed);
        }
    }

    private void publish(AuthPrincipal principal, AuditAction action, UUID secretId, UUID vaultId, String details) {
        auditEvents.publish(
                principal.userId(), principal.email(), action, ResourceType.SECRET, secretId, vaultId, details);
    }

    private static ResourceRef secretRef(UUID secretId) {
        return new ResourceRef(ResourceType.SECRET, secretId);
    }

    private void requireManage(AuthPrincipal principal, UUID vaultId) {
        accessControl.requireEntry(principal, vaultId);
        accessControl.require(principal, new ResourceRef(ResourceType.VAULT, vaultId), AccessLevel.MANAGE);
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

    private Map<UUID, String> emailsOf(List<Secret> secrets) {
        var ids = secrets.stream()
                .map(Secret::getDeletedBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
    }

    private TrashedSecretResponse toResponse(Secret secret, Map<UUID, String> emails) {
        Instant deletedAt = Objects.requireNonNull(secret.getDeletedAt());
        UUID deletedBy = secret.getDeletedBy();
        return new TrashedSecretResponse(
                secret.requireId(),
                secret.getVaultId(),
                secret.getFolderId(),
                secret.getName(),
                secret.getType(),
                deletedBy == null ? null : emails.get(deletedBy),
                deletedAt,
                deletedAt.plus(trashProperties.retention()));
    }
}