package com.example.template.vault.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.dto.ResourceMember;
import com.example.template.access.service.AccessControl;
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
import com.example.template.vault.dto.VaultMemberResponse;
import com.example.template.vault.repository.VaultRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.template.vault.model.VaultType;
import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.group.dto.GroupOption;
import com.example.template.group.service.GroupMembership;
import com.example.template.vault.dto.VaultGroupMemberResponse;
import org.jspecify.annotations.Nullable;

/**
 * Who may use a vault (spec 3 and 4.4): members with MANAGE add, change and remove members;
 * administrators may do the same on any vault to recover access (spec 4.8), which is logged.
 * A vault always keeps at least one MANAGE member, and auditors never get access to secrets.
 */
@Service
public class VaultMemberService {

    private static final Logger log = LoggerFactory.getLogger(VaultMemberService.class);

    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final GroupMembership groupMembership;
    private final @Nullable AuditEventPublisher auditEvents;

    public VaultMemberService(
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            GroupMembership groupMembership,
            @Nullable AuditEventPublisher auditEvents) {
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.groupMembership = groupMembership;
        this.auditEvents = auditEvents;
    }

    /** "Who has access to this vault?" — sorted by e-mail. */
    @Transactional(readOnly = true)
    public List<VaultMemberResponse> list(AuthPrincipal principal, UUID vaultId) {
        var vault = requireMemberManagement(principal, vaultId);
        var members = accessControl.membersOf(vault);
        Map<UUID, String> emails = emailsOf(members);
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

    /** Adds a user (found by e-mail) with the given level, or changes their level if already a member. */
    @Transactional
    public VaultMemberResponse add(AuthPrincipal principal, UUID vaultId, AddVaultMemberRequest request) {
        var vault = requireMemberManagement(principal, vaultId);
        var user = userRepository
                .findByEmail(request.email().strip())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        return setLevel(principal, vault, user, request.accessLevel(), request.expiresAt());
    }

    /** Changes a member's level and time limit; NO_ACCESS removes them. */
    @Transactional
    public VaultMemberResponse update(
            AuthPrincipal principal, UUID vaultId, UUID userId, UpdateVaultMemberRequest request) {
        var vault = requireMemberManagement(principal, vaultId);
        var user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        return setLevel(principal, vault, user, request.accessLevel(), request.expiresAt());
    }

    /** Removes a member from the vault — immediately (spec 4.4: "revoke access immediately"). */
    @Transactional
    public void remove(AuthPrincipal principal, UUID vaultId, UUID userId) {
        var vault = requireMemberManagement(principal, vaultId);
        ensureNotLastManager(vault, userId, AccessLevel.NO_ACCESS);
        accessControl.revoke(userId, vault);
        accessControl.revokeInside(userId, vaultId);    
        log.info("User {} removed from vault {} by {}", userId, vaultId, principal.userId());
        publishPermission(principal.userId(), vaultId, "user " + userId + " removed");
    }


    /** The groups with access to the vault — sorted by name. */
    @Transactional(readOnly = true)
    public List<VaultGroupMemberResponse> listGroups(AuthPrincipal principal, UUID vaultId) {
        var vault = requireMemberManagement(principal, vaultId);
        var grants = accessControl.groupMembersOf(vault);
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

    /** All groups a manager can choose from when sharing the vault. */
    @Transactional(readOnly = true)
    public List<GroupOption> groupOptions(AuthPrincipal principal, UUID vaultId) {
        requireMemberManagement(principal, vaultId);
        return groupMembership.all();
    }

    /** Gives a group a level on the vault (until {@code expiresAt}, null: no end) or changes it; NO_ACCESS removes the group. */
    @Transactional
    public VaultGroupMemberResponse setGroupLevel(
            AuthPrincipal principal, UUID vaultId, UUID groupId, AccessLevel level, @Nullable Instant expiresAt) {
        var vault = requireMemberManagement(principal, vaultId);
        if (!groupMembership.exists(groupId)) {
            throw new ApiException(ErrorCode.GROUP_NOT_FOUND);
        }
        if (level != AccessLevel.NO_ACCESS) {
            requireShareable(vaultId);
        }
        accessControl.grantToGroup(groupId, vault, level, expiresAt);
        if (level == AccessLevel.NO_ACCESS) {
            accessControl.revokeInsideFromGroup(groupId, vaultId);
        }
        log.info("Group {} set to {} on vault {} by {}", groupId, level, vaultId, principal.userId());
        publishPermission(principal.userId(), vaultId, "group " + groupId + " set to " + level);
        var name = groupMembership.namesOf(List.of(groupId)).getOrDefault(groupId, "");
        // The list (reloaded by the frontend) shows the full state, a temporary upgrade's fallback included.
        return new VaultGroupMemberResponse(groupId, name, level, level == AccessLevel.NO_ACCESS ? null : expiresAt, null);
    }

    /** Removes a group from the vault — its members lose what they had through it, immediately. */
    @Transactional
    public void removeGroup(AuthPrincipal principal, UUID vaultId, UUID groupId) {
        var vault = requireMemberManagement(principal, vaultId);
        accessControl.revokeFromGroup(groupId, vault);
        accessControl.revokeInsideFromGroup(groupId, vaultId);
        log.info("Group {} removed from vault {} by {}", groupId, vaultId, principal.userId());
        publishPermission(principal.userId(), vaultId, "group " + groupId + " removed");
    }    

    private VaultMemberResponse setLevel(
            AuthPrincipal principal, ResourceRef vault, User user, AccessLevel level, @Nullable Instant expiresAt) {
        if (level != AccessLevel.NO_ACCESS) {
            requireShareable(vault.id());
        }
        if (user.getRole() == Role.AUDITOR && level != AccessLevel.NO_ACCESS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Auditors never get access to secrets");
        }
        // A manager whose MANAGE will end counts as leaving: the vault must keep a manager without a time limit.
        ensureNotLastManager(vault, user.requireId(), expiresAt == null ? level : AccessLevel.NO_ACCESS);
        accessControl.grant(user.requireId(), vault, level, expiresAt);
        if (level == AccessLevel.NO_ACCESS) {
            accessControl.revokeInside(user.requireId(), vault.id());
        }
        log.info("User {} set to {} on vault {} by {}", user.requireId(), level, vault.id(), principal.userId());
        publishPermission(principal.userId(), vault.id(), "user " + user.requireId() + " set to " + level);
        return new VaultMemberResponse(
                user.requireId(), user.getEmail(), level, level == AccessLevel.NO_ACCESS ? null : expiresAt, null);
    }

    /**
     * Nobody can be given access to a personal vault (private to its owner, spec 4.2) or to an
     * archived vault (read-only). Removing someone is always allowed.
     */
    private void requireShareable(UUID vaultId) {
        vaultRepository.findById(vaultId).ifPresent(found -> {
            if (found.getType() == VaultType.PERSONAL) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "A personal vault cannot be shared");
            }
            if (found.isArchived()) {
                throw new ApiException(ErrorCode.VAULT_ARCHIVED);
            }
        });
    }

    /** Managers of the vault — and administrators, to recover access (logged as a warning for the audit trail). */
    private ResourceRef requireMemberManagement(AuthPrincipal principal, UUID vaultId) {
        var vault = new ResourceRef(ResourceType.VAULT, vaultId);
        if (principal.role() == Role.ADMINISTRATOR) {
            if (!vaultRepository.existsById(vaultId)) {
                throw new ApiException(ErrorCode.VAULT_NOT_FOUND);
            }
            if (!accessControl.levelOf(principal, vault).includes(AccessLevel.MANAGE)) {
                log.warn("Administrator {} manages the members of vault {} (access recovery)", principal.userId(), vaultId);
                if (auditEvents != null) {
                    auditEvents.publish(
                            principal.userId(),
                            AuditAction.ADMIN_ACTION,
                            ResourceType.VAULT,
                            vaultId,
                            "administrator access recovery");
                }
            }
            return vault;
        }
        accessControl.require(principal, vault, AccessLevel.MANAGE);
        return vault;
    }

    /** Refuses to demote or remove the only member with MANAGE — the vault would have no manager left. */
    private void ensureNotLastManager(ResourceRef vault, UUID userId, AccessLevel newLevel) {
        if (newLevel == AccessLevel.MANAGE) {
            return;
        }
        var managers = accessControl.membersOf(vault).stream()
                .filter(member -> member.level() == AccessLevel.MANAGE)
                .map(ResourceMember::userId)
                .toList();
        if (managers.size() == 1 && managers.contains(userId)) {
            throw new ApiException(ErrorCode.LAST_MANAGER);
        }
    }

    private Map<UUID, String> emailsOf(List<ResourceMember> members) {
        var ids = members.stream().map(ResourceMember::userId).toList();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
    }

    private void publishPermission(UUID actorId, UUID vaultId, String details) {
        if (auditEvents != null) {
            auditEvents.publish(actorId, AuditAction.PERMISSION_CHANGED, ResourceType.VAULT, vaultId, details);
        }
    }
}