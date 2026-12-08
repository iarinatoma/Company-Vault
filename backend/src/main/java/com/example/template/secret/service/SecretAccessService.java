package com.example.template.secret.service;

import com.example.template.access.dto.EffectiveAccess;
import com.example.template.access.service.AccessControl;
import com.example.template.group.service.GroupMembership;
import com.example.template.secret.dto.SecretAccessResponse;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Who has access to this secret?" (spec 4.4). Lists everyone who can see the secret — with their
 * effective level and where it comes from (the secret, its folder or the vault; own grant or a
 * group) — so a manager can check it before sharing or after removing someone.
 */
@Service
public class SecretAccessService {

    private final SecretRepository secretRepository;
    private final VaultRepository vaultRepository;
    private final UserRepository userRepository;
    private final AccessControl accessControl;
    private final GroupMembership groupMembership;

    public SecretAccessService(
            SecretRepository secretRepository,
            VaultRepository vaultRepository,
            UserRepository userRepository,
            AccessControl accessControl,
            GroupMembership groupMembership) {
        this.secretRepository = secretRepository;
        this.vaultRepository = vaultRepository;
        this.userRepository = userRepository;
        this.accessControl = accessControl;
        this.groupMembership = groupMembership;
    }

    /**
     * Needs MANAGE on the secret — like the access list of a vault or folder. An administrator may
     * look at any secret outside personal vaults (metadata only, spec 4.7). Sorted by e-mail.
     */
    @Transactional(readOnly = true)
    public List<SecretAccessResponse> list(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        var secret = new ResourceRef(ResourceType.SECRET, secretId);
        requireOverview(principal, vaultId, secret);

        var entries = accessControl.whoCanReach(secret);
        Map<UUID, User> users = userRepository
                .findAllById(entries.stream().map(EffectiveAccess::userId).toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, user -> user));
        var groupIds = new HashSet<UUID>();
        for (var entry : entries) {
            var groupId = entry.viaGroupId();
            if (groupId != null) {
                groupIds.add(groupId);
            }
        }
        var groupNames = groupMembership.namesOf(groupIds);

        var result = new ArrayList<SecretAccessResponse>();
        for (var entry : entries) {
            var user = users.get(entry.userId());
            if (user == null || user.getRole() == Role.AUDITOR) {
                continue;
            }
            var groupId = entry.viaGroupId();
            result.add(new SecretAccessResponse(
                    entry.userId(),
                    user.getEmail(),
                    entry.level(),
                    entry.grantedOn().type(),
                    groupId != null ? groupNames.get(groupId) : null));
        }
        result.sort(Comparator.comparing(SecretAccessResponse::email));
        return List.copyOf(result);
    }

    /** Same order as every secret operation: may enter the vault (403) → secret exists (404) → MANAGE (403). */
    private void requireOverview(AuthPrincipal principal, UUID vaultId, ResourceRef secret) {
        if (principal.role() == Role.ADMINISTRATOR) {
            var vault = vaultRepository.findById(vaultId).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
            if (vault.getType() != VaultType.PERSONAL) {
                requireExists(vaultId, secret.id());
                return;
            }
        }
        accessControl.requireEntry(principal, vaultId);
        requireExists(vaultId, secret.id());
        accessControl.require(principal, secret, AccessLevel.MANAGE);
    }

    private void requireExists(UUID vaultId, UUID secretId) {
        if (secretRepository.findByIdAndVaultId(secretId, vaultId).isEmpty()) {
            throw new ApiException(ErrorCode.SECRET_NOT_FOUND);
        }
    }
}