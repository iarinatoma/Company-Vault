package com.example.template.access.service;

import com.example.template.access.dto.AccessLevelResponse;
import com.example.template.access.dto.EffectiveAccess;
import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.access.dto.ResourceMember;
import com.example.template.access.model.AccessGrant;
import com.example.template.access.model.GrantState;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.secret.repository.SecretRepository;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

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
    private final FolderRepository folderRepository;
    private final SecretRepository secretRepository;

    public AccessControl(
            AccessGrantRepository accessGrantRepository,
            GroupAccessGrantRepository groupAccessGrantRepository,
            GroupMembership groupMembership,
            FolderRepository folderRepository,
            SecretRepository secretRepository) {
        this.accessGrantRepository = accessGrantRepository;
        this.groupAccessGrantRepository = groupAccessGrantRepository;
        this.groupMembership = groupMembership;
        this.folderRepository = folderRepository;
        this.secretRepository = secretRepository;
    }

    /**
     * The caller's effective level on a resource (spec 4.4: inheritance project → folder → secret
     * with override). Starting at the resource itself and walking up to its vault, the first level
     * that has any grant for the caller — their own or one of their groups' — decides, even if it
     * is lower than the one above it (override). On that level the highest of own and group grants
     * wins. No grant anywhere on the way means NO_ACCESS. An auditor never gets access.
     */
    @Transactional(readOnly = true)
    public AccessLevel levelOf(AuthPrincipal principal, ResourceRef resource) {
        if (principal.role() == Role.AUDITOR) {
            return AccessLevel.NO_ACCESS;
        }
        var groupIds = groupMembership.groupIdsOf(principal.userId());
        @Nullable ResourceRef current = resource;
        while (current != null) {
            var granted = grantedOn(principal.userId(), groupIds, current);
            if (granted.isPresent()) {
                return granted.get();
            }
            current = parentOf(current);
        }
        return AccessLevel.NO_ACCESS;
    }

    /** The highest level the user holds on exactly this resource, own or through a group; empty if none. */
    private Optional<AccessLevel> grantedOn(UUID userId, Set<UUID> groupIds, ResourceRef resource) {
        var now = Instant.now();
        var own = accessGrantRepository
                .findByUserIdAndResourceTypeAndResourceId(userId, resource.type(), resource.id())
                .map(grant -> grant.state().levelAt(now))
                .stream();
        Stream<AccessLevel> viaGroups = groupIds.isEmpty()
                ? Stream.empty()
                : groupAccessGrantRepository
                        .findAllByGroupIdInAndResourceTypeAndResourceId(groupIds, resource.type(), resource.id())
                        .stream()
                        .map(grant -> grant.state().levelAt(now))
                        .filter(Objects::nonNull);
        return Stream.concat(own, viaGroups).max(Enum::compareTo);
    }

    /** Where a resource sits: a folder in its vault, a secret in its folder or directly in its vault. */
    private @Nullable ResourceRef parentOf(ResourceRef resource) {
        return switch (resource.type()) {
            case FOLDER -> folderRepository.findById(resource.id())
                    .map(folder -> new ResourceRef(ResourceType.VAULT, folder.getVaultId()))
                    .orElse(null);
            case SECRET -> secretRepository.findById(resource.id())
                    .map(secret -> {
                        UUID folderId = secret.getFolderId();
                        return folderId != null
                                ? new ResourceRef(ResourceType.FOLDER, folderId)
                                : new ResourceRef(ResourceType.VAULT, secret.getVaultId());
                    })
                    .orElse(null);
            case VAULT, PROJECT -> null;
        };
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
     * May the caller open the vault at all? Yes with READ on the vault itself, or with an explicit
     * grant of at least READ (own or through a group) on one of its folders or secrets — e.g. a
     * contractor who was given just one folder (spec 4.4). What they then see is decided per item.
     */
    @Transactional(readOnly = true)
    public boolean canEnter(AuthPrincipal principal, UUID vaultId) {
        if (levelOf(principal, new ResourceRef(ResourceType.VAULT, vaultId)).includes(AccessLevel.READ)) {
            return true;
        }
        if (principal.role() == Role.AUDITOR) {
            return false;
        }
        var groupIds = groupMembership.groupIdsOf(principal.userId());
        return insideOf(vaultId).stream()
                .anyMatch(resource -> grantedOn(principal.userId(), groupIds, resource)
                        .map(level -> level.includes(AccessLevel.READ))
                        .orElse(false));
    }

    /** Throws FORBIDDEN unless {@link #canEnter} — the first check of every secret and folder operation. */
    @Transactional(readOnly = true)
    public void requireEntry(AuthPrincipal principal, UUID vaultId) {
        if (!canEnter(principal, vaultId)) {
            log.warn("Access denied: user {} cannot enter vault {}", principal.userId(), vaultId);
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
                .filter(grant -> reaches(grant.state(), minimum))
                .forEach(grant -> ids.add(grant.getResourceId()));
        var groupIds = groupMembership.groupIdsOf(principal.userId());
        if (!groupIds.isEmpty()) {
            groupAccessGrantRepository.findAllByGroupIdInAndResourceType(groupIds, type).stream()
                    .filter(grant -> reaches(grant.state(), minimum))
                    .forEach(grant -> ids.add(grant.getResourceId()));
        }
        return Set.copyOf(ids);
    }

    /**
     * The vaults the caller can enter ({@link #canEnter}): those they can read, plus those where they
     * hold an explicit grant of at least READ — own or through a group — on a folder or a secret.
     * An auditor gets none.
     */
    @Transactional(readOnly = true)
    public Set<UUID> enterableVaultIds(AuthPrincipal principal) {
        if (principal.role() == Role.AUDITOR) {
            return Set.of();
        }
        var ids = new HashSet<UUID>(resourceIdsOf(principal, ResourceType.VAULT, AccessLevel.READ));
        folderRepository.findAllById(resourceIdsOf(principal, ResourceType.FOLDER, AccessLevel.READ))
                .forEach(folder -> ids.add(folder.getVaultId()));
        secretRepository.findAllById(resourceIdsOf(principal, ResourceType.SECRET, AccessLevel.READ))
                .forEach(secret -> ids.add(secret.getVaultId()));
        return Set.copyOf(ids);
    }    

    /**
     * Every user with a direct grant on the resource that still counts: their level now, its end and,
     * for a temporary upgrade, the level they fall back to afterwards (spec 4.4).
     */
    @Transactional(readOnly = true)
    public List<ResourceMember> membersOf(ResourceRef resource) {
        return accessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()).stream()
                .map(grant -> {
                    var current = grant.state().currentAt(Instant.now());
                    return current == null
                            ? null
                            : new ResourceMember(
                                    grant.getUserId(), current.level(), current.expiresAt(), current.fallbackLevel());
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /** Every group with a not expired grant on the resource, its level and its end. */
    @Transactional(readOnly = true)
    public List<ResourceGroupMember> groupMembersOf(ResourceRef resource) {
        return groupAccessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()).stream()
                .map(grant -> {
                    var current = grant.state().currentAt(Instant.now());
                    return current == null
                            ? null
                            : new ResourceGroupMember(
                                    grant.getGroupId(), current.level(), current.expiresAt(), current.fallbackLevel());
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * "Who has access to this?" (spec 4.4): every user who reaches the resource with at least READ,
     * worked out exactly like {@link #levelOf} — from the resource up to its vault, the first level
     * with a grant for them (own or through a group) decides, and on that level the highest grant wins.
     * Each entry says on which level that grant sits and, if it came from a group, which one.
     * Roles are not known here: the caller leaves out auditors, who never get access.
     */
    @Transactional(readOnly = true)
    public List<EffectiveAccess> whoCanReach(ResourceRef resource) {
        var chain = new ArrayList<ResourceRef>();
        for (@Nullable ResourceRef current = resource; current != null; current = parentOf(current)) {
            chain.add(current);
        }
        var userGrants = new ArrayList<Map<UUID, AccessLevel>>();
        var groupGrants = new ArrayList<Map<UUID, AccessLevel>>();
        var candidates = new LinkedHashSet<UUID>();
        for (var level : chain) {
            var users = new HashMap<UUID, AccessLevel>();
            for (var grant : accessGrantRepository.findAllByResourceTypeAndResourceId(level.type(), level.id())) {
                var now = grant.state().levelAt(Instant.now());
                if (now != null) {
                    users.put(grant.getUserId(), now);
                }
            }
            var groups = new HashMap<UUID, AccessLevel>();
            for (var grant : groupAccessGrantRepository.findAllByResourceTypeAndResourceId(level.type(), level.id())) {
                var now = grant.state().levelAt(Instant.now());
                if (now != null) {
                    groups.put(grant.getGroupId(), now);
                }
            }
            userGrants.add(users);
            groupGrants.add(groups);
            candidates.addAll(users.keySet());
            groups.keySet().forEach(groupId -> candidates.addAll(groupMembership.memberIdsOf(groupId)));
        }
        var result = new ArrayList<EffectiveAccess>();
        for (var userId : candidates) {
            var groupIds = groupMembership.groupIdsOf(userId);
            for (int i = 0; i < chain.size(); i++) {
                @Nullable AccessLevel own = userGrants.get(i).get(userId);
                @Nullable UUID bestGroup = null;
                @Nullable AccessLevel groupLevel = null;
                for (var entry : groupGrants.get(i).entrySet()) {
                    if (groupIds.contains(entry.getKey())
                            && (groupLevel == null || entry.getValue().compareTo(groupLevel) > 0)) {
                        bestGroup = entry.getKey();
                        groupLevel = entry.getValue();
                    }
                }
                if (own == null && groupLevel == null) {
                    continue;
                }
                boolean viaGroup = groupLevel != null && (own == null || groupLevel.compareTo(own) > 0);
                AccessLevel level = viaGroup ? groupLevel : own;
                if (level != null && level.includes(AccessLevel.READ)) {
                    result.add(new EffectiveAccess(userId, level, chain.get(i), viaGroup ? bestGroup : null));
                }
                break;
            }
        }
        return List.copyOf(result);
    }

    /** Sets a user's level on a resource, replacing any previous one, with no time limit; NO_ACCESS removes the grant. */
    @Transactional
    public void grant(UUID userId, ResourceRef resource, AccessLevel level) {
        grant(userId, resource, level, null);
    }

    /**
     * Sets a user's level on a resource until {@code expiresAt} (spec 4.4: time-limited access);
     * {@code null} means no end. A higher level with an end date is a temporary upgrade that falls
     * back to what they had (see {@link GrantState#next}). NO_ACCESS on a vault removes the grant;
     * on a folder or secret it is stored as an override.
     */
    @Transactional
    public void grant(UUID userId, ResourceRef resource, AccessLevel level, @Nullable Instant expiresAt) {
        if (level == AccessLevel.NO_ACCESS && resource.type() == ResourceType.VAULT) {
            revoke(userId, resource);
            return;
        }
        var existing = accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(
                userId, resource.type(), resource.id());
        var state = GrantState.next(existing.map(AccessGrant::state).orElse(null), level, expiresAt, Instant.now());
        var grant = existing.orElseGet(() -> newGrant(userId, resource));
        grant.apply(state);
        accessGrantRepository.save(grant);
        log.info("Granted {} on {} {} to user {}: {}", level, resource.type(), resource.id(), userId, state);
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

    /** Sets a group's level on a resource, replacing any previous one, with no time limit; NO_ACCESS removes the grant. */
    @Transactional
    public void grantToGroup(UUID groupId, ResourceRef resource, AccessLevel level) {
        grantToGroup(groupId, resource, level, null);
    }

    /** Sets a group's level on a resource until {@code expiresAt} ({@code null}: no end), with upgrades like {@link #grant}. */
    @Transactional
    public void grantToGroup(UUID groupId, ResourceRef resource, AccessLevel level, @Nullable Instant expiresAt) {
        if (level == AccessLevel.NO_ACCESS && resource.type() == ResourceType.VAULT) {
            revokeFromGroup(groupId, resource);
            return;
        }
        var existing = groupAccessGrantRepository.findByGroupIdAndResourceTypeAndResourceId(
                groupId, resource.type(), resource.id());
        var state = GrantState.next(existing.map(GroupAccessGrant::state).orElse(null), level, expiresAt, Instant.now());
        var grant = existing.orElseGet(() -> newGroupGrant(groupId, resource));
        grant.apply(state);
        groupAccessGrantRepository.save(grant);
        log.info("Granted {} on {} {} to group {}: {}", level, resource.type(), resource.id(), groupId, state);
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


    /**
     * "Removed from the vault means removed from everything in it" (spec 4.4: revoke access
     * immediately): drops the user's own grants on every folder and secret of the vault.
     */
    @Transactional
    public void revokeInside(UUID userId, UUID vaultId) {
        insideWithTrash(vaultId).forEach(resource -> revoke(userId, resource));
    }

    /** The same for a group that is removed from the vault. */
    @Transactional
    public void revokeInsideFromGroup(UUID groupId, UUID vaultId) {
        insideWithTrash(vaultId).forEach(resource -> revokeFromGroup(groupId, resource));
    }

    /** Removes every user and group grant on the folders and secrets of a vault that is being deleted. */
    @Transactional
    public void revokeAllInside(UUID vaultId) {
        insideWithTrash(vaultId).forEach(this::revokeAll);
    }

    /**
     * Handles every grant whose end lies before {@code now} (the access check already ignores the
     * expired part). A temporary upgrade falls back to its base, which is stored as the grant from
     * then on. A grant with nothing left is deleted; on a vault that counts as being removed from the
     * vault, so the grants on its folders and secrets go with it (rule 6). Returns how many expired
     * grants were found.
     */
    @Transactional
    public int removeExpired(Instant now) {
        var expired = accessGrantRepository.findAllByExpiresAtBefore(now);
        for (var grant : expired) {
            var rest = grant.state().currentAt(now);
            if (rest != null) {
                grant.apply(rest);
                accessGrantRepository.save(grant);
                log.info("Temporary access of user {} on {} {} ended; back to {}",
                        grant.getUserId(), grant.getResourceType(), grant.getResourceId(), rest.level());
                continue;
            }
            if (grant.getResourceType() == ResourceType.VAULT) {
                revokeInside(grant.getUserId(), grant.getResourceId());
            }
            accessGrantRepository.delete(grant);
            log.info("Access of user {} on {} {} expired", grant.getUserId(), grant.getResourceType(), grant.getResourceId());
        }
        var expiredForGroups = groupAccessGrantRepository.findAllByExpiresAtBefore(now);
        for (var grant : expiredForGroups) {
            var rest = grant.state().currentAt(now);
            if (rest != null) {
                grant.apply(rest);
                groupAccessGrantRepository.save(grant);
                log.info("Temporary access of group {} on {} {} ended; back to {}",
                        grant.getGroupId(), grant.getResourceType(), grant.getResourceId(), rest.level());
                continue;
            }
            if (grant.getResourceType() == ResourceType.VAULT) {
                revokeInsideFromGroup(grant.getGroupId(), grant.getResourceId());
            }
            groupAccessGrantRepository.delete(grant);
            log.info("Access of group {} on {} {} expired", grant.getGroupId(), grant.getResourceType(), grant.getResourceId());
        }
        return expired.size() + expiredForGroups.size();
    }

    /** Does a grant give at least {@code minimum} right now (upgrade or fallback, whichever counts)? */
    private static boolean reaches(GrantState state, AccessLevel minimum) {
        var level = state.levelAt(Instant.now());
        return level != null && level.includes(minimum);
    }

    /** Every folder and secret of a vault, as resources. */
    private List<ResourceRef> insideOf(UUID vaultId) {
        var folders = folderRepository.findAllByVaultIdOrderByNameAsc(vaultId).stream()
                .map(folder -> new ResourceRef(ResourceType.FOLDER, folder.requireId()));
        var secrets = secretRepository.findAllByVaultIdOrderByNameAsc(vaultId).stream()
                .map(secret -> new ResourceRef(ResourceType.SECRET, secret.requireId()));
        return Stream.concat(folders, secrets).toList();
    }    

    /**
     * {@link #insideOf} plus the secrets in the trash. Used when grants are removed: a trashed secret
     * keeps its grants, so removing someone from the vault must reach them too. Not used to decide who
     * may enter — a trashed secret opens no door.
     */
    private List<ResourceRef> insideWithTrash(UUID vaultId) {
        var trashed = secretRepository.findTrashByVaultId(vaultId).stream()
                .map(secret -> new ResourceRef(ResourceType.SECRET, secret.requireId()));
        return Stream.concat(insideOf(vaultId).stream(), trashed).toList();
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