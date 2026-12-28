package com.example.template.access.service;

import com.example.template.access.dto.EffectiveAccess;
import com.example.template.access.dto.ResourceAccessOverviewResponse;
import com.example.template.access.dto.ResourceAccessOverviewResponse.BlockedOverrideEntry;
import com.example.template.access.dto.ResourceAccessOverviewResponse.GroupAccessEntry;
import com.example.template.access.dto.ResourceAccessOverviewResponse.UserAccessEntry;
import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.access.dto.ResourceMember;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.group.service.GroupMembership;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
import com.example.template.vault.service.VaultMemberService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
 * "Who has access?" view and immediate revocation for vaults, folders, and secrets (spec 4.4).
 * Uses {@link AccessControl} as single source of truth for inheritance and group resolution.
 */
@Service
public class ResourceAccessService {

    private static final Logger log = LoggerFactory.getLogger(ResourceAccessService.class);

    private final AccessControl accessControl;
    private final VaultMemberService vaultMemberService;
    private final VaultRepository vaultRepository;
    private final FolderRepository folderRepository;
    private final SecretRepository secretRepository;
    private final UserRepository userRepository;
    private final GroupMembership groupMembership;

    public ResourceAccessService(
            AccessControl accessControl,
            VaultMemberService vaultMemberService,
            VaultRepository vaultRepository,
            FolderRepository folderRepository,
            SecretRepository secretRepository,
            UserRepository userRepository,
            GroupMembership groupMembership) {
        this.accessControl = accessControl;
        this.vaultMemberService = vaultMemberService;
        this.vaultRepository = vaultRepository;
        this.folderRepository = folderRepository;
        this.secretRepository = secretRepository;
        this.userRepository = userRepository;
        this.groupMembership = groupMembership;
    }

    /**
     * Returns everyone (users and groups) who can currently reach the resource, plus explicit NO_ACCESS overrides.
     */
    @Transactional(readOnly = true)
    public ResourceAccessOverviewResponse getOverview(
            AuthPrincipal principal, ResourceType resourceType, UUID resourceId) {
        var resource = new ResourceRef(resourceType, resourceId);
        UUID vaultId = resolveVaultIdAndVerifyExists(resource);
        requireManageOrAdmin(principal, resource, vaultId);

        // 1. Effective users calculated by AccessControl (handles Vault -> Folder -> Secret inheritance + groups)
        List<EffectiveAccess> effectiveUsers = accessControl.whoCanReach(resource);

        Map<UUID, User> usersById = userRepository.findAllById(
                        effectiveUsers.stream().map(EffectiveAccess::userId).toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, u -> u));

        // Direct grants on the target resource (to attach expiresAt / fallbackLevel)
        Map<UUID, ResourceMember> directUserGrants = accessControl.membersOf(resource).stream()
                .collect(Collectors.toMap(ResourceMember::userId, m -> m));

        // 2. Collect groups along the hierarchy (resource -> folder -> vault), closest wins
        List<ResourceRef> hierarchy = buildHierarchy(resource);
        Map<UUID, GroupAccessEntry> effectiveGroupsById = new LinkedHashMap<>();
        List<UUID> allGroupIds = new ArrayList<>();
        effectiveUsers.stream()
                .map(EffectiveAccess::viaGroupId)
                .filter(id -> id != null)
                .forEach(allGroupIds::add);

        for (ResourceRef levelRef : hierarchy) {
            for (ResourceGroupMember gm : accessControl.groupMembersOf(levelRef)) {
                allGroupIds.add(gm.groupId());
                if (effectiveGroupsById.containsKey(gm.groupId())) {
                    continue; // Closer override already decided this group
                }
                if (gm.level() == AccessLevel.NO_ACCESS) {
                    continue; // Blocked at this level
                }
                boolean isDirect = levelRef.equals(resource);
                effectiveGroupsById.put(
                        gm.groupId(),
                        new GroupAccessEntry(
                                gm.groupId(),
                                "", // filled below
                                gm.level(),
                                levelRef.type(),
                                levelRef.id(),
                                gm.expiresAt(),
                                gm.thenLevel(),
                                isDirect,
                                isDirect,
                                !isDirect && resourceType != ResourceType.VAULT));
            }
        }

        Map<UUID, String> groupNames = groupMembership.namesOf(allGroupIds.stream().distinct().toList());

        List<GroupAccessEntry> groupEntries = effectiveGroupsById.values().stream()
                .map(g -> new GroupAccessEntry(
                        g.groupId(),
                        groupNames.getOrDefault(g.groupId(), ""),
                        g.level(),
                        g.grantedOnType(),
                        g.grantedOnId(),
                        g.expiresAt(),
                        g.fallbackLevel(),
                        g.directOnResource(),
                        g.canRevokeDirect(),
                        g.canBlockOverride()))
                .sorted(Comparator.comparing(GroupAccessEntry::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        // 3. Map effective users (excluding AUDITOR role as enforced by AccessControl)
        List<UserAccessEntry> userEntries = effectiveUsers.stream()
                .filter(ea -> {
                    User u = usersById.get(ea.userId());
                    return u != null && u.getRole() != Role.AUDITOR;
                })
                .map(ea -> {
                    User user = usersById.get(ea.userId());
                    boolean isDirectOwn = ea.viaGroupId() == null && ea.grantedOn().equals(resource);
                    ResourceMember directMeta = isDirectOwn ? directUserGrants.get(ea.userId()) : null;
                    boolean canBlock = !isDirectOwn
                            && ea.viaGroupId() == null
                            && resourceType != ResourceType.VAULT;

                    return new UserAccessEntry(
                            ea.userId(),
                            user != null ? user.getEmail() : "",
                            ea.level(),
                            ea.grantedOn().type(),
                            ea.grantedOn().id(),
                            ea.viaGroupId(),
                            ea.viaGroupId() != null ? groupNames.getOrDefault(ea.viaGroupId(), "") : null,
                            directMeta != null ? directMeta.expiresAt() : null,
                            directMeta != null ? directMeta.thenLevel() : null,
                            isDirectOwn,
                            isDirectOwn,
                            canBlock);
                })
                .sorted(Comparator.comparing(UserAccessEntry::email, String.CASE_INSENSITIVE_ORDER))
                .toList();

        // 4. Explicit NO_ACCESS overrides stored on this FOLDER or SECRET
        List<BlockedOverrideEntry> overrides = new ArrayList<>();
        if (resourceType != ResourceType.VAULT) {
            for (ResourceMember m : accessControl.membersOf(resource)) {
                if (m.level() == AccessLevel.NO_ACCESS) {
                    String email = userRepository.findById(m.userId()).map(User::getEmail).orElse(m.userId().toString());
                    overrides.add(new BlockedOverrideEntry("USER", m.userId(), email));
                }
            }
            for (ResourceGroupMember gm : accessControl.groupMembersOf(resource)) {
                if (gm.level() == AccessLevel.NO_ACCESS) {
                    String name = groupNames.getOrDefault(
                            gm.groupId(),
                            groupMembership.namesOf(List.of(gm.groupId())).getOrDefault(gm.groupId(), gm.groupId().toString()));
                    overrides.add(new BlockedOverrideEntry("GROUP", gm.groupId(), name));
                }
            }
        }

        return new ResourceAccessOverviewResponse(resourceType, resourceId, userEntries, groupEntries, overrides);
    }

    /**
     * Immediately revokes a user's access to a vault, folder, or secret.
     * - On a VAULT: delegates to {@link VaultMemberService#remove} (keeps LAST_MANAGER guard).
     * - On a FOLDER/SECRET: deletes a direct grant if present; if {@code blockInherited} is true
     *   and access comes from a parent, stores an explicit NO_ACCESS override on this resource.
     */
    @Transactional
    public void revokeUserAccess(
            AuthPrincipal principal,
            ResourceType resourceType,
            UUID resourceId,
            UUID targetUserId,
            boolean blockInherited) {
        if (resourceType == ResourceType.VAULT) {
            vaultMemberService.remove(principal, resourceId, targetUserId);
            return;
        }

        var resource = new ResourceRef(resourceType, resourceId);
        UUID vaultId = resolveVaultIdAndVerifyExists(resource);
        requireManageOrAdmin(principal, resource, vaultId);

        boolean hasDirectGrant = accessControl.membersOf(resource).stream()
                .anyMatch(m -> m.userId().equals(targetUserId));

        if (hasDirectGrant) {
            accessControl.revoke(targetUserId, resource);
            if (resourceType == ResourceType.FOLDER) {
                revokeUserGrantsInFolder(targetUserId,vaultId, resourceId);
            }
            log.info(
                    "Direct access on {} {} revoked from user {} by {}",
                    resourceType,
                    resourceId,
                    targetUserId,
                    principal.userId());
        } else if (blockInherited) {
            accessControl.grant(targetUserId, resource, AccessLevel.NO_ACCESS);
            log.info(
                    "Inherited access on {} {} blocked (NO_ACCESS override) for user {} by {}",
                    resourceType,
                    resourceId,
                    targetUserId,
                    principal.userId());
        } else {
            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED,
                    "User has no direct grant on this resource; pass blockInherited=true to override inherited access");
        }
    }

    /**
     * Immediately revokes a group's access to a vault, folder, or secret.
     */
    @Transactional
    public void revokeGroupAccess(
            AuthPrincipal principal,
            ResourceType resourceType,
            UUID resourceId,
            UUID targetGroupId,
            boolean blockInherited) {
        if (resourceType == ResourceType.VAULT) {
            vaultMemberService.removeGroup(principal, resourceId, targetGroupId);
            return;
        }

        var resource = new ResourceRef(resourceType, resourceId);
        UUID vaultId = resolveVaultIdAndVerifyExists(resource);
        requireManageOrAdmin(principal, resource, vaultId);

        boolean hasDirectGrant = accessControl.groupMembersOf(resource).stream()
                .anyMatch(gm -> gm.groupId().equals(targetGroupId));

        if (hasDirectGrant) {
            accessControl.revokeFromGroup(targetGroupId, resource);
            if (resourceType == ResourceType.FOLDER) {
                revokeGroupGrantsInFolder(targetGroupId, vaultId, resourceId);
            }
            log.info(
                    "Direct access on {} {} revoked from group {} by {}",
                    resourceType,
                    resourceId,
                    targetGroupId,
                    principal.userId());
        } else if (blockInherited) {
            accessControl.grantToGroup(targetGroupId, resource, AccessLevel.NO_ACCESS);
            log.info(
                    "Inherited access on {} {} blocked (NO_ACCESS override) for group {} by {}",
                    resourceType,
                    resourceId,
                    targetGroupId,
                    principal.userId());
        } else {
            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED,
                    "Group has no direct grant on this resource; pass blockInherited=true to override inherited access");
        }
    }

    /**
     * Grants or updates a direct user access level on a folder or secret (including NO_ACCESS override).
     */
    @Transactional
    public void setUserAccess(
            AuthPrincipal principal,
            ResourceType resourceType,
            UUID resourceId,
            UUID targetUserId,
            AccessLevel level,
            @Nullable Instant expiresAt) {
        if (resourceType == ResourceType.VAULT) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Use /vaults/{vaultId}/members for vault grants");
        }
        var resource = new ResourceRef(resourceType, resourceId);
        UUID vaultId = resolveVaultIdAndVerifyExists(resource);
        requireManageOrAdmin(principal, resource, vaultId);
        requireVaultShareable(vaultId);

        User target = userRepository.findById(targetUserId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (target.getRole() == Role.AUDITOR && level != AccessLevel.NO_ACCESS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Auditors never get access to secrets");
        }
        accessControl.grant(targetUserId, resource, level, expiresAt);
        log.info("User {} set to {} on {} {} by {}", targetUserId, level, resourceType, resourceId, principal.userId());
    }

    /**
     * Grants or updates a direct group access level on a folder or secret (including NO_ACCESS override).
     */
    @Transactional
    public void setGroupAccess(
            AuthPrincipal principal,
            ResourceType resourceType,
            UUID resourceId,
            UUID targetGroupId,
            AccessLevel level,
            @Nullable Instant expiresAt) {
        if (resourceType == ResourceType.VAULT) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Use /vaults/{vaultId}/members/groups for vault grants");
        }
        var resource = new ResourceRef(resourceType, resourceId);
        UUID vaultId = resolveVaultIdAndVerifyExists(resource);
        requireManageOrAdmin(principal, resource, vaultId);
        requireVaultShareable(vaultId);

        if (!groupMembership.exists(targetGroupId)) {
            throw new ApiException(ErrorCode.GROUP_NOT_FOUND);
        }
        accessControl.grantToGroup(targetGroupId, resource, level, expiresAt);
        log.info("Group {} set to {} on {} {} by {}", targetGroupId, level, resourceType, resourceId, principal.userId());
    }

    private UUID resolveVaultIdAndVerifyExists(ResourceRef resource) {
        return switch (resource.type()) {
            case VAULT, PROJECT -> {
                if (!vaultRepository.existsById(resource.id())) {
                    throw new ApiException(ErrorCode.VAULT_NOT_FOUND);
                }
                yield resource.id();
            }
            case FOLDER -> folderRepository.findById(resource.id())
                    .orElseThrow(() -> new ApiException(ErrorCode.FOLDER_NOT_FOUND))
                    .getVaultId();
            case SECRET -> secretRepository.findById(resource.id())
                    .orElseThrow(() -> new ApiException(ErrorCode.SECRET_NOT_FOUND))
                    .getVaultId();
        };
    }

    private List<ResourceRef> buildHierarchy(ResourceRef resource) {
        List<ResourceRef> chain = new ArrayList<>();
        chain.add(resource);
        if (resource.type() == ResourceType.SECRET) {
            secretRepository.findById(resource.id()).ifPresent(secret -> {
                if (secret.getFolderId() != null) {
                    chain.add(new ResourceRef(ResourceType.FOLDER, secret.getFolderId()));
                }
                chain.add(new ResourceRef(ResourceType.VAULT, secret.getVaultId()));
            });
        } else if (resource.type() == ResourceType.FOLDER) {
            folderRepository.findById(resource.id()).ifPresent(folder ->
                    chain.add(new ResourceRef(ResourceType.VAULT, folder.getVaultId())));
        }
        return chain;
    }

    private void requireManageOrAdmin(AuthPrincipal principal, ResourceRef resource, UUID vaultId) {
        if (principal.role() == Role.ADMINISTRATOR) {
            if (!accessControl.levelOf(principal, resource).includes(AccessLevel.MANAGE)) {
                log.warn(
                        "Administrator {} manages access on {} {} in vault {} (access recovery)",
                        principal.userId(),
                        resource.type(),
                        resource.id(),
                        vaultId);
            }
            return;
        }
        accessControl.require(principal, resource, AccessLevel.MANAGE);
    }

    private void requireVaultShareable(UUID vaultId) {
        vaultRepository.findById(vaultId).ifPresent(vault -> {
            if (vault.getType() == VaultType.PERSONAL) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "A personal vault cannot be shared");
            }
            if (vault.isArchived()) {
                throw new ApiException(ErrorCode.VAULT_ARCHIVED);
            }
        });
    }

    /** Live and trashed secrets: a trashed one keeps its grants until it is deleted for good. */
    private List<Secret> secretsWithTrash(UUID vaultId) {
        var secrets = new ArrayList<>(secretRepository.findAllByVaultIdOrderByNameAsc(vaultId));
        secrets.addAll(secretRepository.findTrashByVaultId(vaultId));
        return secrets;
    }

    private void revokeUserGrantsInFolder(UUID userId, UUID vaultId, UUID folderId) {
        secretsWithTrash(vaultId).stream()
                .filter(secret -> folderId.equals(secret.getFolderId()))
                .forEach(secret ->
                        accessControl.revoke(userId, new ResourceRef(ResourceType.SECRET, secret.requireId())));
    }

    private void revokeGroupGrantsInFolder(UUID groupId, UUID vaultId, UUID folderId) {
        secretsWithTrash(vaultId).stream()
                .filter(secret -> folderId.equals(secret.getFolderId()))
                .forEach(secret ->
                        accessControl.revokeFromGroup(groupId, new ResourceRef(ResourceType.SECRET, secret.requireId())));
    }
}