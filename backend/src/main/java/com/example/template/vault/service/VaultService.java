package com.example.template.vault.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.service.AccessControl;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.dto.CreateVaultRequest;
import com.example.template.vault.dto.VaultResponse;
import com.example.template.vault.model.Vault;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.vault.dto.UpdateVaultRequest;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.template.vault.dto.CreateProjectVaultRequest;
import com.example.template.folder.repository.FolderRepository;

/**
 * Vaults: creation, the list a user may see, and the metadata of one vault. Who may use a vault is
 * decided by {@link AccessControl}; its data key is created by {@link EnvelopeEncryption}.
 * Administrators see the metadata of every vault (spec 4.7) but get no automatic access to secrets.
 */
@Service
public class VaultService {

    private static final Logger log = LoggerFactory.getLogger(VaultService.class);

    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final EnvelopeEncryption envelopeEncryption;
    private final SecretRepository secretRepository;
    private final FolderRepository folderRepository;
    private final @Nullable AuditEventPublisher auditEvents;

    public VaultService(
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            SecretRepository secretRepository,
            FolderRepository folderRepository) {
        this(vaultRepository, userRepository, accessControl, envelopeEncryption,
                secretRepository, folderRepository, null);
    }

    @Autowired
    public VaultService(
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            SecretRepository secretRepository,
            FolderRepository folderRepository,
            @Nullable AuditEventPublisher auditEvents) {
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.envelopeEncryption = envelopeEncryption;
        this.secretRepository = secretRepository;
        this.folderRepository = folderRepository;
        this.auditEvents = auditEvents;
    }

    /**
     * Creates a general vault: stores it, gives it its own data key and makes the chosen owner its
     * manager. The creating admin gets no grant — unless they chose themselves as owner.
     */
    @Transactional
    public VaultResponse createGeneral(AuthPrincipal admin, CreateVaultRequest request) {
        return create(admin, VaultType.GENERAL, request.name(), request.description(), request.ownerId());
    }

    /**
     * Creates a project vault. A project owner manages their own project vault; an administrator
     * chooses its owner and, as for general vaults, gets no access unless they choose themselves.
     */
    @Transactional
    public VaultResponse createProject(AuthPrincipal principal, CreateProjectVaultRequest request) {
        UUID ownerId = principal.userId();
        if (principal.role() == Role.ADMINISTRATOR) {
            UUID chosen = request.ownerId();
            if (chosen == null) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "An administrator must choose the owner");
            }
            ownerId = chosen;
        }
        return create(principal, VaultType.PROJECT, request.name(), request.description(), ownerId);
    }

    /** Creates a project vault on behalf of an approved project creation request. */
    @Transactional
    public VaultResponse createProjectForOwner(
            AuthPrincipal admin, UUID ownerId, String name, @Nullable String description) {
        return create(admin, VaultType.PROJECT, name, description, ownerId);
    }
    /** Creates the registering user's personal vault and makes them its manager. */
    @Transactional
    public VaultResponse createPersonal(AuthPrincipal owner) {
        return create(owner, VaultType.PERSONAL, "Personal vault", null, owner.userId());
    }

    /** Stores the vault, creates its data key and gives the owner MANAGE — shared by every vault type. */
    private VaultResponse create(
            AuthPrincipal creator, VaultType type, String name, @Nullable String description, UUID ownerId) {
        if (!userRepository.existsById(ownerId)) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND);
        }
        var vault = new Vault();
        vault.setName(name.strip());
        vault.setDescription(blankToNull(description));
        vault.setType(type);
        vault.setCreatedBy(creator.userId());
        vault = vaultRepository.save(vault);

        var resource = refOf(vault);
        envelopeEncryption.ensureKey(resource);
        accessControl.grant(ownerId, resource, AccessLevel.MANAGE);
        log.info("{} vault {} created by {} with owner {}", type, vault.requireId(), creator.userId(), ownerId);
        publish(creator, AuditAction.VAULT_CREATED, vault.requireId(), type + " vault created");
        return toResponse(vault, accessControl.levelOf(creator, resource));
    }

    /**
     * Admins: every active general and project vault (metadata only) — other users' personal vaults
     * stay private (spec 4.2). Everyone else: the active vaults they can read.
     */
    @Transactional(readOnly = true)
    public List<VaultResponse> list(AuthPrincipal principal) {
        var enterable = accessControl.enterableVaultIds(principal);
        List<Vault> vaults;
        if (principal.role() == Role.ADMINISTRATOR) {
            vaults = vaultRepository.findAllByArchivedFalseOrderByNameAsc().stream()
                    .filter(vault -> vault.getType() != VaultType.PERSONAL || enterable.contains(vault.requireId()))
                    .toList();
        } else {
            vaults = enterable.isEmpty()
                    ? List.of()
                    : vaultRepository.findAllByIdInAndArchivedFalseOrderByNameAsc(enterable);
        }
        return vaults.stream()
                .map(vault -> toResponse(
                        vault, accessControl.levelOf(principal, refOf(vault)), enterable.contains(vault.requireId())))
                .toList();
    }

    /**
     * One vault's metadata. Admins may see any general or project vault; a personal vault — like
     * every vault for everyone else — needs at least READ.
     */
    @Transactional(readOnly = true)
    public VaultResponse get(AuthPrincipal principal, UUID id) {
        var resource = new ResourceRef(ResourceType.VAULT, id);
        boolean admin = principal.role() == Role.ADMINISTRATOR;
        if (!admin) {
            accessControl.requireEntry(principal, id);
        }
        var vault = vaultRepository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        if (admin && vault.getType() == VaultType.PERSONAL) {
            accessControl.requireEntry(principal, id);
        }
        return toResponse(vault, accessControl.levelOf(principal, resource), accessControl.canEnter(principal, id));
    }

    /** Renames a vault and updates its description. Needs MANAGE and the vault must not be archived. */
    @Transactional
    public VaultResponse update(AuthPrincipal principal, UUID id, UpdateVaultRequest request) {
        var resource = new ResourceRef(ResourceType.VAULT, id);
        accessControl.require(principal, resource, AccessLevel.MANAGE);
        var vault = vaultRepository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        if (vault.isArchived()) {
            throw new ApiException(ErrorCode.VAULT_ARCHIVED);
        }
        vault.setName(request.name().strip());
        vault.setDescription(blankToNull(request.description()));
        vault = vaultRepository.save(vault);
        publish(principal, AuditAction.VAULT_UPDATED, vault.requireId(), "vault metadata updated");
        return toResponse(vault, accessControl.levelOf(principal, resource));
    }

    /** Archives a vault. Needs MANAGE because it makes the vault read-only for everyone; the DEK is kept. */
    @Transactional
    public VaultResponse archive(AuthPrincipal principal, UUID id) {
        var resource = new ResourceRef(ResourceType.VAULT, id);
        accessControl.require(principal, resource, AccessLevel.MANAGE);
        var vault = vaultRepository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        requireNotPersonal(vault);
        vault.setArchived(true);
        vault = vaultRepository.save(vault);
        publish(principal, AuditAction.VAULT_ARCHIVED, vault.requireId(), "vault archived");
        return toResponse(vault, accessControl.levelOf(principal, resource));
    }

    /**
     * Permanently deletes a vault. Needs MANAGE. Deletes its DEK first, then secrets, folders and
     * access grants, and finally the vault itself (folders reference the vault, so they go before it).
     */
    @Transactional
    public void delete(AuthPrincipal principal, UUID id) {
        var resource = new ResourceRef(ResourceType.VAULT, id);
        accessControl.require(principal, resource, AccessLevel.MANAGE);
        var vault = vaultRepository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        requireNotPersonal(vault);
        envelopeEncryption.deleteKey(resource);
        accessControl.revokeAllInside(id);
        secretRepository.deleteAllByVaultId(id);
        folderRepository.deleteAllByVaultId(id);
        accessControl.revokeAll(resource);
        vaultRepository.deleteById(id);
        log.info("Vault {} permanently deleted by {}", id, principal.userId());
        publish(principal, AuditAction.VAULT_DELETED, id, "vault permanently deleted");
    }

    private void publish(AuthPrincipal principal, AuditAction action, UUID targetId, String details) {
        if (auditEvents != null) {
            auditEvents.publish(
                    principal.userId(),
                    principal.email(),
                    action,
                    ResourceType.VAULT,
                    targetId,
                    targetId,
                    details);
        }
    }

    /** Every user keeps exactly one personal vault, so it can be neither archived nor deleted. */
    private static void requireNotPersonal(Vault vault) {
        if (vault.getType() == VaultType.PERSONAL) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
    }

    private static ResourceRef refOf(Vault vault) {
        return new ResourceRef(ResourceType.VAULT, vault.requireId());
    }

    /** For a caller whose own level decides whether they can open the vault (create, rename, archive). */
    private static VaultResponse toResponse(Vault vault, AccessLevel level) {
        return toResponse(vault, level, level.includes(AccessLevel.READ));
    }

    private static VaultResponse toResponse(Vault vault, AccessLevel level, boolean canEnter) {
        return new VaultResponse(
                vault.requireId(),
                vault.getName(),
                vault.getDescription(),
                vault.getType(),
                vault.isArchived(),
                Objects.requireNonNull(vault.getCreatedAt()),
                level,
                canEnter);
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}