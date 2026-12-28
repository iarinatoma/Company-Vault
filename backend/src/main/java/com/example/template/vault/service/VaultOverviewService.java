package com.example.template.vault.service;

import com.example.template.access.dto.ResourceGroupMember;
import com.example.template.access.dto.ResourceMember;
import com.example.template.access.service.AccessControl;
import com.example.template.group.service.GroupMembership;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.repository.VaultSecretCount;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.dto.PersonalVaultCountResponse;
import com.example.template.vault.dto.VaultOverviewResponse;
import com.example.template.vault.model.Vault;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The administrators' overview of all vaults and projects (spec 4.7): every general and project
 * vault, archived ones included, with its owners and how many members, groups and live secrets it
 * has. Personal vaults are private (spec 4.2), so they are only counted, never listed. Metadata
 * only — nothing is decrypted, and the overview gives the administrator no access to any vault.
 */
@Service
public class VaultOverviewService {

    private final VaultRepository vaultRepository;
    private final SecretRepository secretRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final GroupMembership groupMembership;

    public VaultOverviewService(
            VaultRepository vaultRepository,
            SecretRepository secretRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            GroupMembership groupMembership) {
        this.vaultRepository = vaultRepository;
        this.secretRepository = secretRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.groupMembership = groupMembership;
    }

    /** Every general and project vault, sorted by name; only for administrators. */
    @Transactional(readOnly = true)
    public List<VaultOverviewResponse> overview(AuthPrincipal principal) {
        requireAdministrator(principal);
        var vaults = vaultRepository.findAll().stream()
                .filter(vault -> vault.getType() != VaultType.PERSONAL)
                .sorted(Comparator.comparing((Vault vault) -> vault.getName().toLowerCase(Locale.ROOT))
                        .thenComparing(Vault::requireId))
                .toList();
        Map<UUID, Long> secretCounts = secretRepository.countPerVault().stream()
                .collect(Collectors.toMap(VaultSecretCount::getVaultId, VaultSecretCount::getSecretCount));

        var groupMembers = new HashMap<UUID, List<UUID>>();
        var access = new HashMap<UUID, VaultAccess>();
        var userIds = new HashSet<UUID>();
        for (var vault : vaults) {
            var vaultAccess = accessOf(vault, groupMembers);
            access.put(vault.requireId(), vaultAccess);
            userIds.addAll(vaultAccess.reached());
            UUID createdBy = vault.getCreatedBy();
            if (createdBy != null) {
                userIds.add(createdBy);
            }
        }
        Map<UUID, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::requireId, Function.identity()));

        return vaults.stream()
                .map(vault -> toResponse(vault, access.get(vault.requireId()), secretCounts, users))
                .toList();
    }

    /** How many personal vaults exist; only for administrators. */
    @Transactional(readOnly = true)
    public PersonalVaultCountResponse personalVaultCount(AuthPrincipal principal) {
        requireAdministrator(principal);
        return new PersonalVaultCountResponse(vaultRepository.countByType(VaultType.PERSONAL));
    }

    private static void requireAdministrator(AuthPrincipal principal) {
        if (principal.role() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /** Who reaches a vault: its own members and the members of the groups granted on it. */
    private VaultAccess accessOf(Vault vault, Map<UUID, List<UUID>> groupMembers) {
        var ref = new ResourceRef(ResourceType.VAULT, vault.requireId());
        List<ResourceMember> members = accessControl.membersOf(ref).stream()
                .filter(member -> member.level() != AccessLevel.NO_ACCESS)
                .toList();
        List<ResourceGroupMember> groups = accessControl.groupMembersOf(ref).stream()
                .filter(group -> group.level() != AccessLevel.NO_ACCESS)
                .toList();

        Set<UUID> reached = new HashSet<>();
        members.forEach(member -> reached.add(member.userId()));
        for (var group : groups) {
            reached.addAll(groupMembers.computeIfAbsent(group.groupId(), groupMembership::memberIdsOf));
        }
        List<UUID> owners = members.stream()
                .filter(member -> member.level() == AccessLevel.MANAGE)
                .map(ResourceMember::userId)
                .toList();
        return new VaultAccess(owners, reached, groups.size());
    }

    private static VaultOverviewResponse toResponse(
            Vault vault, VaultAccess access, Map<UUID, Long> secretCounts, Map<UUID, User> users) {
        List<String> ownerEmails = access.owners().stream()
                .map(users::get)
                .filter(Objects::nonNull)
                .map(User::getEmail)
                .sorted()
                .toList();
        int memberCount = (int) access.reached().stream()
                .map(users::get)
                .filter(user -> user != null && user.getRole() != Role.AUDITOR)
                .count();
        UUID createdBy = vault.getCreatedBy();
        @Nullable User creator = createdBy == null ? null : users.get(createdBy);
        return new VaultOverviewResponse(
                vault.requireId(),
                vault.getName(),
                vault.getDescription(),
                vault.getType(),
                vault.isArchived(),
                ownerEmails,
                memberCount,
                access.groupCount(),
                secretCounts.getOrDefault(vault.requireId(), 0L),
                creator == null ? null : creator.getEmail(),
                Objects.requireNonNull(vault.getCreatedAt()));
    }

    /** The owners (MANAGE), everyone who reaches the vault, and how many groups are granted on it. */
    private record VaultAccess(List<UUID> owners, Set<UUID> reached, int groupCount) {}
}