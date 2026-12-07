package com.example.template.access.service;

import com.example.template.access.dto.AccessLevelResponse;
import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.access.dto.ResourceMember;
import com.example.template.access.model.AccessGrant;
import com.example.template.access.model.GroupAccessGrant;
import com.example.template.access.repository.AccessGrantRepository;
import com.example.template.access.repository.GroupAccessGrantRepository;
import com.example.template.group.service.GroupMembership;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The central permission check for vaults, projects, folders and secrets. Every service method
 * that touches such a resource asks here first — e.g. {@code require(principal, secret, WRITE)}
 * before editing a secret — instead of deciding on its own.
 *
 * <p>A user's level on a resource is the highest of their own grant and the grants of every
 * group they belong to (spec 4.4: access for a user or a group). Role rules on top:
 * <ul>
 *   <li>AUDITOR never reaches a resource — not even through a group: auditors read audit logs,
 *       never secret values (spec, section 3).</li>
 *   <li>ADMINISTRATOR gets no automatic access (spec 4.7) — they need a grant like anyone else.</li>
 * </ul>
 */
@Service
public class AccessControl {

    private static final Logger log = LoggerFactory.getLogger(AccessControl.class);

    private final AccessGrantRepository accessGrantRepository;
    private final GroupAccessGrantRepository groupAccessGrantRepository;
    private final GroupMembership groupMembership;

    public AccessControl(
            AccessGrantRepository accessGrantRepository,
            GroupAccessGrantRepository groupAccessGrantRepository,
            GroupMembership groupMembership) {
        this.accessGrantRepository = accessGrantRepository;
        this.groupAccessGrantRepository = groupAccessGrantRepository;
        this.groupMembership = groupMembership;
    }

    /** The caller's effective level: the highest of their own grant and their groups' grants. */
    @Transactional(readOnly = true)
    public AccessLevel levelOf(AuthPrincipal principal, ResourceRef resource) {
        if (principal.role() == Role.AUDITOR) {
            return AccessLevel.NO_ACCESS;
        }
        var direct = accessGrantRepository
                .findByUserIdAndResourceTypeAndResourceId(principal.userId(), resource.type(), resource.id())
                .map(AccessGrant::getAccessLevel)
                .orElse(AccessLevel.NO_ACCESS);
        var groupIds = groupMembership.groupIdsOf(principal.userId());
        if (groupIds.isEmpty()) {
            return direct;
        }
        var viaGroups = groupAccessGrantRepository
                .findAllByGroupIdInAndResourceTypeAndResourceId(groupIds, resource.type(), resource.id())
                .stream()
                .map(GroupAccessGrant::getAccessLevel);
        return Stream.concat(Stream.of(direct), viaGroups)
                .max(Enum::compareTo)
                .orElse(AccessLevel.NO_ACCESS);
    }

    /** {@link #levelOf} as a response for the frontend. */
    @Transactional(readOnly = true)
    public AccessLevelResponse describe(AuthPrincipal principal, ResourceRef resource) {
        return new AccessLevelResponse(resource.type(), resource.id(), levelOf(principal, resource));
    }

    /** Throws FORBIDDEN unless the caller has at least {@code required} on the resource. */
    @Transactional(readOnly = true)
    public void require(AuthPrincipal principal, ResourceRef resource, AccessLevel required) {
        if (!levelOf(principal, resource).includes(required)) {
            log.warn(
                    "Access denied: user {} needs {} on {} {}",
                    principal.userId(),
                    required,
                    resource.type(),
                    resource.id());
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * The ids of all resources of one type the caller can reach with at least {@code minimum} —
     * their own grants and their groups' grants. An auditor gets none.
     */
    @Transactional(readOnly = true)
    public Set<UUID> resourceIdsOf(AuthPrincipal principal, ResourceType type, AccessLevel minimum) {
        if (principal.role() == Role.AUDITOR) {
            return Set.of();
        }
        var ids = new HashSet<UUID>();
        accessGrantRepository.findAllByUserIdAndResourceType(principal.userId(), type).stream()
                .filter(grant -> grant.getAccessLevel().includes(minimum))
                .forEach(grant -> ids.add(grant.getResourceId()));
        var groupIds = groupMembership.groupIdsOf(principal.userId());
        if (!groupIds.isEmpty()) {
            groupAccessGrantRepository.findAllByGroupIdInAndResourceType(groupIds, type).stream()
                    .filter(grant -> grant.getAccessLevel().includes(minimum))
                    .forEach(grant -> ids.add(grant.getResourceId()));
        }
        return Set.copyOf(ids);
    }

    /** Every user with a direct grant on the resource and their level (spec 4.4). */
    @Transactional(readOnly = true)
    public List<ResourceMember> membersOf(ResourceRef resource) {
        return accessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()).stream()
                .map(grant -> new ResourceMember(grant.getUserId(), grant.getAccessLevel()))
                .toList();
    }

    /** Every group with a grant on the resource and its level. */
    @Transactional(readOnly = true)
    public List<ResourceGroupMember> groupMembersOf(ResourceRef resource) {
        return groupAccessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()).stream()
                .map(grant -> new ResourceGroupMember(grant.getGroupId(), grant.getAccessLevel()))
                .toList();
    }

    /** Sets a user's level on a resource, replacing any previous one; NO_ACCESS removes the grant. */
    @Transactional
    public void grant(UUID userId, ResourceRef resource, AccessLevel level) {
        if (level == AccessLevel.NO_ACCESS) {
            revoke(userId, resource);
            return;
        }
        var grant = accessGrantRepository
                .findByUserIdAndResourceTypeAndResourceId(userId, resource.type(), resource.id())
                .orElseGet(() -> newGrant(userId, resource));
        grant.setAccessLevel(level);
        accessGrantRepository.save(grant);
        log.info("Granted {} on {} {} to user {}", level, resource.type(), resource.id(), userId);
    }

    /** Removes a user's grant on a resource, if there is one. */
    @Transactional
    public void revoke(UUID userId, ResourceRef resource) {
        accessGrantRepository
                .findByUserIdAndResourceTypeAndResourceId(userId, resource.type(), resource.id())
                .ifPresent(grant -> {
                    accessGrantRepository.delete(grant);
                    log.info("Revoked access on {} {} from user {}", resource.type(), resource.id(), userId);
                });
    }

    /** Sets a group's level on a resource, replacing any previous one; NO_ACCESS removes the grant. */
    @Transactional
    public void grantToGroup(UUID groupId, ResourceRef resource, AccessLevel level) {
        if (level == AccessLevel.NO_ACCESS) {
            revokeFromGroup(groupId, resource);
            return;
        }
        var grant = groupAccessGrantRepository
                .findByGroupIdAndResourceTypeAndResourceId(groupId, resource.type(), resource.id())
                .orElseGet(() -> newGroupGrant(groupId, resource));
        grant.setAccessLevel(level);
        groupAccessGrantRepository.save(grant);
        log.info("Granted {} on {} {} to group {}", level, resource.type(), resource.id(), groupId);
    }

    /** Removes a group's grant on a resource, if there is one. */
    @Transactional
    public void revokeFromGroup(UUID groupId, ResourceRef resource) {
        groupAccessGrantRepository
                .findByGroupIdAndResourceTypeAndResourceId(groupId, resource.type(), resource.id())
                .ifPresent(grant -> {
                    groupAccessGrantRepository.delete(grant);
                    log.info("Revoked access on {} {} from group {}", resource.type(), resource.id(), groupId);
                });
    }

    /** Removes every user and group grant on a resource that is being deleted. */
    @Transactional
    public void revokeAll(ResourceRef resource) {
        accessGrantRepository.deleteAllByResource(resource.type(), resource.id());
        groupAccessGrantRepository.deleteAllByResource(resource.type(), resource.id());
    }

    private static AccessGrant newGrant(UUID userId, ResourceRef resource) {
        var grant = new AccessGrant();
        grant.setUserId(userId);
        grant.setResourceType(resource.type());
        grant.setResourceId(resource.id());
        return grant;
    }

    private static GroupAccessGrant newGroupGrant(UUID groupId, ResourceRef resource) {
        var grant = new GroupAccessGrant();
        grant.setGroupId(groupId);
        grant.setResourceType(resource.type());
        grant.setResourceId(resource.id());
        return grant;
    }
}