package com.example.template.secret.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.service.AccessControl;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.CreateSecretRequest;
import com.example.template.secret.dto.CustomField;
import com.example.template.secret.dto.MoveSecretRequest;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.dto.SecretResponse;
import com.example.template.secret.dto.SecretValueResponse;
import com.example.template.secret.dto.UpdateSecretRequest;
import com.example.template.secret.event.SecretTrashedEvent;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretType;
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
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Secrets of a vault. Who may do what is decided per secret (spec 4.4: inheritance vault → folder →
 * secret with override): a user first needs to be able to enter the vault ({@link
 * AccessControl#requireEntry}), then the level on the secret itself counts — READ to see and reveal,
 * WRITE to edit, MANAGE to delete — and WRITE on the folder (or the vault root) where a secret goes.
 * Encryption stays per vault: every secret of a vault uses the vault's data key. Every edit that
 * changes the content first keeps the previous content as a version ({@link SecretVersionService}).
 */
@Service
public class SecretService {

    private static final Logger log = LoggerFactory.getLogger(SecretService.class);

    private final SecretRepository secretRepository;
    private final SecretVersionRepository secretVersionRepository;
    private final FolderRepository folderRepository;
    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final EnvelopeEncryption envelopeEncryption;
    private final @Nullable AuditEventPublisher auditEvents;
    private final ApplicationEventPublisher events;

    @Autowired
    public SecretService(
            SecretRepository secretRepository,
            SecretVersionRepository secretVersionRepository,
            FolderRepository folderRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            ApplicationEventPublisher events) {
        this(secretRepository, secretVersionRepository, folderRepository, vaultRepository, userRepository,
                accessControl, envelopeEncryption, null, events);
    }

    public SecretService(
            SecretRepository secretRepository,
            SecretVersionRepository secretVersionRepository,
            FolderRepository folderRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            @Nullable AuditEventPublisher auditEvents,
            ApplicationEventPublisher events) {
        this.secretRepository = secretRepository;
        this.secretVersionRepository = secretVersionRepository;
        this.folderRepository = folderRepository;
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.envelopeEncryption = envelopeEncryption;
        this.auditEvents = auditEvents;
        this.events = events;
    }

    /**
     * Lists secrets of a vault with optional metadata-only search/filtering (spec 4.3).
     * Searches only plain-text name and tags — never decrypts secret values.
     */

    @Transactional(readOnly = true)
    public List<SecretResponse> list(AuthPrincipal principal, UUID vaultId) {
        return list(principal, vaultId, null, null, null, false);
    }
    @Transactional(readOnly = true)
    public List<SecretResponse> list(
            AuthPrincipal principal,
            UUID vaultId,
            @Nullable String query,
            @Nullable String tag,
            @Nullable UUID folderId,
            boolean rootOnly) {
        accessControl.requireEntry(principal, vaultId);
        String normalizedQuery = normalizeFilter(query);
        String normalizedTag = normalizeFilter(tag);

        // Only the secrets the caller may READ — a folder or secret with NO_ACCESS for them stays hidden.
        var visible = secretRepository.findAllByVaultIdOrderByNameAsc(vaultId).stream()
                .filter(secret -> matchesFolder(secret, folderId, rootOnly))
                .filter(secret -> matchesQuery(secret, normalizedQuery))
                .filter(secret -> matchesTag(secret, normalizedTag))
                .map(secret -> new Visible(secret, levelOn(principal, secret.requireId())))
                .filter(item -> item.level().includes(AccessLevel.READ))
                .toList();

        var emails = emailsOf(visible.stream().map(Visible::secret).toList());
        return visible.stream().map(item -> toResponse(item.secret(), item.level(), emails)).toList();
    }

    /** A secret together with the caller's level on it. */
    private record Visible(Secret secret, AccessLevel level) {}

    /** Decrypts one value on explicit request ("reveal", spec 4.3) — the event the audit log will record. */
    @Transactional(readOnly = true)
    public SecretValueResponse reveal(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        accessControl.requireEntry(principal, vaultId);
        var secret = find(vaultId, secretId);
        accessControl.require(principal, secretRef(secretId), AccessLevel.READ);
        var vault = vaultRef(vaultId);
        log.info("Secret {} in vault {} revealed by {}", secretId, vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_VIEWED, secretId, vaultId, "secret value revealed");
        String value = envelopeEncryption.decrypt(vault, secret.getEncryptedValue());
        return new SecretValueResponse(value, decryptFields(vault, secret));
    }

    @Transactional(readOnly = true)
    public void copy(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        accessControl.requireEntry(principal, vaultId);
        var secret = find(vaultId, secretId);
        accessControl.require(principal, secretRef(secretId), AccessLevel.READ);
        publish(principal, AuditAction.SECRET_COPIED, secret.requireId(), vaultId, "secret value copied");
    }

    @Transactional
    public SecretResponse create(AuthPrincipal principal, UUID vaultId, CreateSecretRequest request) {
        accessControl.requireEntry(principal, vaultId);
        validateFolderBelongsToVault(vaultId, request.folderId());
        requireAt(principal, vaultId, request.folderId(), AccessLevel.WRITE);
        requireNotArchived(vaultId);
        var vault = vaultRef(vaultId);
        envelopeEncryption.ensureKey(vault);

        var secret = new Secret();
        secret.setVaultId(vaultId);
        secret.setFolderId(request.folderId());
        secret.setName(request.name().strip());
        secret.setDescription(blankToNull(request.description()));
        secret.setTags(serializeTags(request.tags()));
        secret.setExpiresAt(request.expiresAt());
        secret.setEncryptedValue(envelopeEncryption.encrypt(vault, request.value()));
        SecretType requestedType = request.type();
        SecretType type = requestedType != null ? requestedType : SecretType.API_KEY;
        secret.setType(type);
        secret.setEncryptedFields(encryptFields(vault, type, request.fields()));
        secret.setCreatedBy(principal.userId());
        secret.setUpdatedBy(principal.userId());
        secret = secretRepository.save(secret);

        log.info("Secret {} created in vault {} by {}", secret.requireId(), vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_CREATED, secret.requireId(), vaultId, "secret created");
        return toResponse(secret, levelOn(principal, secret.requireId()), emailsOf(List.of(secret)));
    }

    /**
     * Updates metadata and, if {@code value} is non-blank, re-encrypts the new value. If the content
     * changes, the previous content is saved first as the secret's next version; an edit that
     * changes nothing (or only the folder) saves no version.
     */
    @Transactional
    public SecretResponse update(
            AuthPrincipal principal, UUID vaultId, UUID secretId, UpdateSecretRequest request) {
        accessControl.requireEntry(principal, vaultId);
        var secret = find(vaultId, secretId);
        accessControl.require(principal, secretRef(secretId), AccessLevel.WRITE);
        requireNotArchived(vaultId);
        validateFolderBelongsToVault(vaultId, request.folderId());
        var vault = vaultRef(vaultId);
        if (!Objects.equals(secret.getFolderId(), request.folderId())) {
            requireAt(principal, vaultId, request.folderId(), AccessLevel.WRITE);
        }
        var previous = SecretVersion.snapshotOf(secret);

        secret.setName(request.name().strip());
        secret.setFolderId(request.folderId());
        secret.setDescription(blankToNull(request.description()));
        secret.setTags(serializeTags(request.tags()));
        secret.setExpiresAt(request.expiresAt());

        // The same value or fields again are no change: they keep their ciphertext and need no version.
        String value = request.value();
        if (value != null
                && !value.isBlank()
                && !value.equals(envelopeEncryption.decrypt(vault, secret.getEncryptedValue()))) {
            secret.setEncryptedValue(envelopeEncryption.encrypt(vault, value));
        }
        SecretType requestedType = request.type();
        if (requestedType != null) {
            secret.setType(requestedType);
        }
        SecretFields fields = request.fields();
        if (fields != null) {
            var normalized = normalizeFields(secret.getType(), fields);
            if (!normalized.equals(decryptFields(vault, secret))) {
                secret.setEncryptedFields(encryptNormalized(vault, normalized));
            }
        }
        secret.setUpdatedBy(principal.userId());
        if (!previous.sameContentAs(secret)) {
            saveAsNextVersion(previous);
        }
        secret = secretRepository.saveAndFlush(secret);

        log.info("Secret {} in vault {} updated by {}", secretId, vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_UPDATED, secretId, vaultId, "secret updated");
        return toResponse(secret, levelOn(principal, secretId), emailsOf(List.of(secret)));
    }

    /**
     * Moves a secret:
     * - Same vault (folder to folder / root): needs WRITE on the secret and on where it goes. Folders share the
     *   vault's DEK, so only folderId changes (no re-encryption).
     * - Different vault: needs MANAGE on the secret (it leaves the vault) and WRITE on where it goes; decrypts with
     *   the old vault's DEK and re-encrypts with the target vault's DEK — its old versions too.
     */
    @Transactional
    public SecretResponse move(
            AuthPrincipal principal, UUID sourceVaultId, UUID secretId, MoveSecretRequest request) {
        UUID destinationVaultId = request.targetVaultId() != null ? request.targetVaultId() : sourceVaultId;
        boolean crossVault = !destinationVaultId.equals(sourceVaultId);

        accessControl.requireEntry(principal, sourceVaultId);
        if (!crossVault) {
            accessControl.require(principal, secretRef(secretId), AccessLevel.WRITE);
            requireNotArchived(sourceVaultId);
            validateFolderBelongsToVault(sourceVaultId, request.targetFolderId());
            requireAt(principal, sourceVaultId, request.targetFolderId(), AccessLevel.WRITE);
            var secret = find(sourceVaultId, secretId);
            secret.setFolderId(request.targetFolderId());
            secret.setUpdatedBy(principal.userId());
            secret = secretRepository.saveAndFlush(secret);
            log.info(
                    "Secret {} moved to folder {} in vault {} by {}",
                    secretId,
                    request.targetFolderId(),
                    sourceVaultId,
                    principal.userId());
            publish(principal, AuditAction.SECRET_MOVED, secretId, sourceVaultId, "secret moved within vault");
            return toResponse(secret, levelOn(principal, secretId), emailsOf(List.of(secret)));
        }

        // Cross-vault move: leaving the source vault needs MANAGE on the secret; arriving needs WRITE where it goes.
        accessControl.require(principal, secretRef(secretId), AccessLevel.MANAGE);
        requireNotArchived(sourceVaultId);
        validateFolderBelongsToVault(destinationVaultId, request.targetFolderId());
        requireAt(principal, destinationVaultId, request.targetFolderId(), AccessLevel.WRITE);
        requireNotArchived(destinationVaultId);
        var sourceVaultRef = vaultRef(sourceVaultId);
        var targetVaultRef = vaultRef(destinationVaultId);

        var secret = find(sourceVaultId, secretId);
        String plainValue = envelopeEncryption.decrypt(sourceVaultRef, secret.getEncryptedValue());
        envelopeEncryption.ensureKey(targetVaultRef);
        String reEncryptedValue = envelopeEncryption.encrypt(targetVaultRef, plainValue);
        String encryptedFields = secret.getEncryptedFields();
        if (encryptedFields != null) {
            String plainFields = envelopeEncryption.decrypt(sourceVaultRef, encryptedFields);
            secret.setEncryptedFields(envelopeEncryption.encrypt(targetVaultRef, plainFields));
        }

        reEncryptVersions(secretId, sourceVaultRef, targetVaultRef);

        secret.setVaultId(destinationVaultId);
        secret.setFolderId(request.targetFolderId());
        secret.setEncryptedValue(reEncryptedValue);
        secret.setUpdatedBy(principal.userId());
        secret = secretRepository.saveAndFlush(secret);

        log.info(
                "Secret {} moved from vault {} to vault {} (folder {}) by {}",
                secretId,
                sourceVaultId,
                destinationVaultId,
                request.targetFolderId(),
                principal.userId());
        publish(principal, AuditAction.SECRET_MOVED, secretId, destinationVaultId,
                "secret moved between vaults");
        return toResponse(secret, levelOn(principal, secretId), emailsOf(List.of(secret)));
    }

    /**
     * Moves the secret to the trash (soft delete); needs MANAGE on the secret (spec 3: "Manage
     * (share/delete)"). It disappears from every list and lookup at once and its share links are
     * removed. Its own grants stay, so a restore brings back exactly the same access; they go when
     * the secret is deleted for good. A vault manager can restore it until the retention period ends.
     */
    @Transactional
    public void delete(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        accessControl.requireEntry(principal, vaultId);
        var secret = find(vaultId, secretId);
        accessControl.require(principal, secretRef(secretId), AccessLevel.MANAGE);
        requireNotArchived(vaultId);
        secret.setDeletedAt(Instant.now());
        secret.setDeletedBy(principal.userId());
        secret.setUpdatedBy(principal.userId());
        secretRepository.saveAndFlush(secret);
        events.publishEvent(new SecretTrashedEvent(secretId, vaultId));
        log.info("Secret {} in vault {} moved to the trash by {}", secretId, vaultId, principal.userId());
        publish(principal, AuditAction.SECRET_DELETED, secretId, vaultId, "secret moved to the trash");
    }

    /** Encrypts the type-specific fields with the vault's data key; none given, nothing is stored. */
    private @Nullable String encryptFields(ResourceRef vault, SecretType type, @Nullable SecretFields fields) {
        if (fields == null) {
            return null;
        }
        return encryptNormalized(vault, normalizeFields(type, fields));
    }

    /** Username and URL belong to a LOGIN only; names of custom fields are stripped. */
    private static SecretFields normalizeFields(SecretType type, SecretFields fields) {
        boolean login = type == SecretType.LOGIN;
        return new SecretFields(
                login ? blankToNull(fields.username()) : null,
                login ? blankToNull(fields.url()) : null,
                fields.customFields().stream()
                        .map(field -> new CustomField(field.name().strip(), field.value()))
                        .toList());
    }

    /** When nothing is left after normalizing, nothing is stored. */
    private @Nullable String encryptNormalized(ResourceRef vault, SecretFields normalized) {
        if (normalized.equals(SecretFields.EMPTY)) {
            return null;
        }
        return envelopeEncryption.encrypt(vault, SecretFieldsJson.write(normalized));
    }

    /** Saves the content a secret had before an edit as its next version. */
    private void saveAsNextVersion(SecretVersion previous) {
        previous.setVersionNumber(secretVersionRepository.findLatestVersionNumber(previous.getSecretId()) + 1);
        secretVersionRepository.save(previous);
    }

    /** The old versions move along with the secret: re-encrypted with the target vault's data key. */
    private void reEncryptVersions(UUID secretId, ResourceRef from, ResourceRef to) {
        for (var version : secretVersionRepository.findAllBySecretIdOrderByVersionNumberDesc(secretId)) {
            version.setEncryptedValue(reEncrypt(from, to, version.getEncryptedValue()));
            String encryptedFields = version.getEncryptedFields();
            if (encryptedFields != null) {
                version.setEncryptedFields(reEncrypt(from, to, encryptedFields));
            }
        }
    }

    private String reEncrypt(ResourceRef from, ResourceRef to, String ciphertext) {
        return envelopeEncryption.encrypt(to, envelopeEncryption.decrypt(from, ciphertext));
    }

    /** Decrypts the type-specific fields; a secret without any has empty fields. */
    private SecretFields decryptFields(ResourceRef vault, Secret secret) {
        String encryptedFields = secret.getEncryptedFields();
        if (encryptedFields == null) {
            return SecretFields.EMPTY;
        }
        return SecretFieldsJson.read(envelopeEncryption.decrypt(vault, encryptedFields));
    }

    private void validateFolderBelongsToVault(UUID vaultId, @Nullable UUID folderId) {
        if (folderId != null && !folderRepository.existsByIdAndVaultId(folderId, vaultId)) {
            throw new ApiException(ErrorCode.FOLDER_NOT_FOUND);
        }
    }

    private static boolean matchesFolder(Secret secret, @Nullable UUID folderId, boolean rootOnly) {
        if (rootOnly) {
            return secret.getFolderId() == null;
        }
        if (folderId != null) {
            return folderId.equals(secret.getFolderId());
        }
        return true;
    }

    private static boolean matchesQuery(Secret secret, @Nullable String normalizedQuery) {
        if (normalizedQuery == null) {
            return true;
        }
        if (secret.getName().toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
            return true;
        }
        String description = secret.getDescription();
        if (description != null && description.toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
            return true;
        }
        return parseTags(secret.getTags()).stream().anyMatch(t -> t.contains(normalizedQuery));
    }

    private static boolean matchesTag(Secret secret, @Nullable String normalizedTag) {
        if (normalizedTag == null) {
            return true;
        }
        return parseTags(secret.getTags()).contains(normalizedTag);
    }

    private static @Nullable String normalizeFilter(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    private static @Nullable String serializeTags(@Nullable List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        String joined = tags.stream()
                .filter(Objects::nonNull)
                .map(t -> t.strip().toLowerCase(Locale.ROOT))
                .filter(t -> !t.isEmpty())
                .map(t -> t.replace(",", ""))
                .distinct()
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    static List<String> parseTags(@Nullable String serialized) {
        if (serialized == null || serialized.isBlank()) {
            return List.of();
        }
        return Arrays.stream(serialized.split(","))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ResourceRef vaultRef(UUID vaultId) {
        return new ResourceRef(ResourceType.VAULT, vaultId);
    }

    private static ResourceRef secretRef(UUID secretId) {
        return new ResourceRef(ResourceType.SECRET, secretId);
    }

    private void publish(
            AuthPrincipal principal,
            AuditAction action,
            UUID targetId,
            UUID projectId,
            String details) {
        if (auditEvents != null) {
            auditEvents.publish(
                    principal.userId(),
                    principal.email(),
                    action,
                    ResourceType.SECRET,
                    targetId,
                    projectId,
                    details);
        }
    }

    /** The caller's effective level on one secret (inherited from its folder and vault unless overridden). */
    private AccessLevel levelOn(AuthPrincipal principal, UUID secretId) {
        return accessControl.levelOf(principal, secretRef(secretId));
    }

    /** The level needed where a secret goes: its folder, or the vault itself for secrets outside any folder. */
    private void requireAt(AuthPrincipal principal, UUID vaultId, @Nullable UUID folderId, AccessLevel level) {
        var target = folderId != null ? new ResourceRef(ResourceType.FOLDER, folderId) : vaultRef(vaultId);
        accessControl.require(principal, target, level);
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

    private Secret find(UUID vaultId, UUID secretId) {
        return secretRepository
                .findByIdAndVaultId(secretId, vaultId)
                .orElseThrow(() -> new ApiException(ErrorCode.SECRET_NOT_FOUND));
    }

    private Map<UUID, String> emailsOf(List<Secret> secrets) {
        var ids = secrets.stream()
                .flatMap(secret -> Stream.of(secret.getCreatedBy(), secret.getUpdatedBy()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
    }

    private static @Nullable String emailOf(Map<UUID, String> emails, @Nullable UUID userId) {
        return userId == null ? null : emails.get(userId);
    }

    private static SecretResponse toResponse(Secret secret, AccessLevel level, Map<UUID, String> emails) {
        return new SecretResponse(
                secret.requireId(),
                secret.getVaultId(),
                secret.getFolderId(),
                secret.getName(),
                secret.getType(),
                secret.getDescription(),
                parseTags(secret.getTags()),
                secret.getExpiresAt(),
                emailOf(emails, secret.getCreatedBy()),
                emailOf(emails, secret.getUpdatedBy()),
                Objects.requireNonNull(secret.getCreatedAt()),
                Objects.requireNonNull(secret.getUpdatedAt()),
                level);
    }
}