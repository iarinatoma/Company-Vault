package com.example.template.folder.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.access.dto.ResourceMember;
import com.example.template.access.service.AccessControl;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.group.dto.GroupOption;
import com.example.template.group.service.GroupMembership;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.dto.AddVaultMemberRequest;
import com.example.template.vault.dto.UpdateVaultMemberRequest;
import com.example.template.vault.dto.VaultGroupMemberResponse;
import com.example.template.vault.dto.VaultMemberResponse;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may use a folder (spec 4.4: access on a folder for a user or group, with override). A grant
 * on the folder overrides what is inherited from the vault — higher or lower, NO_ACCESS included;
 * removing it falls back to the vault. Whoever has MANAGE on the folder, own or inherited
 * ("Manage = share", spec 3), manages its access; administrators too, to recover access (logged).
 */
@Service
public class FolderMemberService {

    private static final Logger log = LoggerFactory.getLogger(FolderMemberService.class);

    private final FolderRepository folderRepository;
    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final GroupMembership groupMembership;
    private final @Nullable AuditEventPublisher auditEvents;

    public FolderMemberService(
            FolderRepository folderRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            GroupMembership groupMembership,
            @Nullable AuditEventPublisher auditEvents) {
        this.folderRepository = folderRepository;
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.groupMembership = groupMembership;
        this.auditEvents = auditEvents;
    }

    /** The users with their own grant on the folder — sorted by e-mail. */
    @Transactional(readOnly = true)
    public List<VaultMemberResponse> list(AuthPrincipal principal, UUID vaultId, UUID folderId) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        var members = accessControl.membersOf(folder);
        Map<UUID, String> emails = userRepository
                .findAllById(members.stream().map(ResourceMember::userId).toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
        return members.stream()
                .map(member -> new VaultMemberResponse(
                        member.userId(),
                        emails.getOrDefault(member.userId(), ""),
                        member.level(),
                        member.expiresAt(),
                        member.thenLevel()))
                .sorted(Comparator.comparing(VaultMemberResponse::email))
                .toList();
    }

    /** Gives a user (found by e-mail) a level on the folder, overriding what they inherit. */
    @Transactional
    public VaultMemberResponse add(
            AuthPrincipal principal, UUID vaultId, UUID folderId, AddVaultMemberRequest request) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        var user = userRepository
                .findByEmail(request.email().strip())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        return setLevel(principal, vaultId, folder, user, request.accessLevel(), request.expiresAt());
    }

    /** Changes a user's level on the folder; NO_ACCESS hides the folder from them. */
    @Transactional
    public VaultMemberResponse update(
            AuthPrincipal principal, UUID vaultId, UUID folderId, UUID userId, UpdateVaultMemberRequest request) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        var user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        return setLevel(principal, vaultId, folder, user, request.accessLevel(), request.expiresAt());
    }

    /** Removes the user's grant on the folder: from now on they get what they inherit from the vault. */
    @Transactional
    public void remove(AuthPrincipal principal, UUID vaultId, UUID folderId, UUID userId) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        accessControl.revoke(userId, folder);
        log.info("Folder grant of user {} on folder {} removed by {}", userId, folderId, principal.userId());
        publishPermission(principal.userId(), folderId, "user " + userId + " removed");
    }

    /** The groups with a grant on the folder — sorted by name. */
    @Transactional(readOnly = true)
    public List<VaultGroupMemberResponse> listGroups(AuthPrincipal principal, UUID vaultId, UUID folderId) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        var grants = accessControl.groupMembersOf(folder);
        Map<UUID, String> names = groupMembership.namesOf(
                grants.stream().map(ResourceGroupMember::groupId).toList());
        return grants.stream()
                .map(grant -> new VaultGroupMemberResponse(
                        grant.groupId(),
                        names.getOrDefault(grant.groupId(), ""),
                        grant.level(),
                        grant.expiresAt(),
                        grant.thenLevel()))
                .sorted(Comparator.comparing(VaultGroupMemberResponse::name))
                .toList();
    }

    /** All groups to choose from when sharing the folder. */
    @Transactional(readOnly = true)
    public List<GroupOption> groupOptions(AuthPrincipal principal, UUID vaultId, UUID folderId) {
        requireFolderManagement(principal, vaultId, folderId);
        return groupMembership.all();
    }

    /** Gives a group a level on the folder (NO_ACCESS included), overriding what its members inherit. */
    @Transactional
    public VaultGroupMemberResponse setGroupLevel(
            AuthPrincipal principal,
            UUID vaultId,
            UUID folderId,
            UUID groupId,
            AccessLevel level,
            @Nullable Instant expiresAt) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        if (!groupMembership.exists(groupId)) {
            throw new ApiException(ErrorCode.GROUP_NOT_FOUND);
        }
        requireShareable(vaultId);
        accessControl.grantToGroup(groupId, folder, level, expiresAt);
        log.info("Group {} set to {} on folder {} by {}", groupId, level, folderId, principal.userId());
        publishPermission(principal.userId(), folderId, "group " + groupId + " set to " + level);
        var name = groupMembership.namesOf(List.of(groupId)).getOrDefault(groupId, "");
        return new VaultGroupMemberResponse(groupId, name, level, expiresAt, null);
    }

    /** Removes a group's grant on the folder: its members fall back to what they inherit. */
    @Transactional
    public void removeGroup(AuthPrincipal principal, UUID vaultId, UUID folderId, UUID groupId) {
        var folder = requireFolderManagement(principal, vaultId, folderId);
        accessControl.revokeFromGroup(groupId, folder);
        log.info("Folder grant of group {} on folder {} removed by {}", groupId, folderId, principal.userId());
        publishPermission(principal.userId(), folderId, "group " + groupId + " removed");
    }

    private VaultMemberResponse setLevel(
            AuthPrincipal principal,
            UUID vaultId,
            ResourceRef folder,
            User user,
            AccessLevel level,
            @Nullable Instant expiresAt) {
        requireShareable(vaultId);
        if (user.getRole() == Role.AUDITOR && level != AccessLevel.NO_ACCESS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Auditors never get access to secrets");
        }
        accessControl.grant(user.requireId(), folder, level, expiresAt);
        log.info("User {} set to {} on folder {} by {}", user.requireId(), level, folder.id(), principal.userId());
        publishPermission(principal.userId(), folder.id(), "user " + user.requireId() + " set to " + level);
        return new VaultMemberResponse(user.requireId(), user.getEmail(), level, expiresAt, null);
    }

    /** No grants inside a personal vault (private, spec 4.2) or an archived vault (read-only). */
    private void requireShareable(UUID vaultId) {
        var vault = vaultRepository.findById(vaultId).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        if (vault.getType() == VaultType.PERSONAL) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "A personal vault cannot be shared");
        }
        if (vault.isArchived()) {
            throw new ApiException(ErrorCode.VAULT_ARCHIVED);
        }
    }

    /**
     * The folder must lie in the vault. Whoever has MANAGE on it (own or inherited) may manage its
     * access; an administrator may too — to recover access, logged — except inside a personal vault.
     */
    private ResourceRef requireFolderManagement(AuthPrincipal principal, UUID vaultId, UUID folderId) {
        if (!folderRepository.existsByIdAndVaultId(folderId, vaultId)) {
            throw new ApiException(ErrorCode.FOLDER_NOT_FOUND);
        }
        var folder = new ResourceRef(ResourceType.FOLDER, folderId);
        boolean personal = vaultRepository.findById(vaultId)
                .map(vault -> vault.getType() == VaultType.PERSONAL)
                .orElse(false);
        if (principal.role() == Role.ADMINISTRATOR && !personal) {
            if (!accessControl.levelOf(principal, folder).includes(AccessLevel.MANAGE)) {
                log.warn("Administrator {} manages access to folder {} (access recovery)", principal.userId(), folderId);
                if (auditEvents != null) {
                    auditEvents.publish(principal.userId(), AuditAction.ADMIN_ACTION, ResourceType.FOLDER, folderId,
                            "administrator access recovery");
                }
            }
            return folder;
        }
        accessControl.require(principal, folder, AccessLevel.MANAGE);
        return folder;
    }

    private void publishPermission(UUID actorId, UUID folderId, String details) {
        if (auditEvents != null) {
            auditEvents.publish(actorId, AuditAction.PERMISSION_CHANGED, ResourceType.FOLDER, folderId, details);
        }
    }
}