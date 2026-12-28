package com.example.template.vault.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.example.template.vault.dto.VaultOverviewResponse;
import com.example.template.vault.model.Vault;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("VaultOverviewService")
class VaultOverviewServiceTest {

    private static final AuthPrincipal ADMIN =
            new AuthPrincipal(UUID.randomUUID(), "admin@example.com", Role.ADMINISTRATOR);

    @Mock
    private VaultRepository vaultRepository;

    @Mock
    private SecretRepository secretRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private GroupMembership groupMembership;

    @InjectMocks
    private VaultOverviewService service;

    /** A row of the live-secret count, as the repository projection returns it. */
    private record Count(UUID getVaultId, long getSecretCount) implements VaultSecretCount {}

    private static Vault vault(String name, VaultType type, boolean archived, UUID createdBy) {
        var vault = new Vault();
        vault.setName(name);
        vault.setType(type);
        vault.setArchived(archived);
        vault.setCreatedBy(createdBy);
        ReflectionTestUtils.setField(vault, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(vault, "createdAt", Instant.parse("2026-12-01T10:00:00Z"));
        return vault;
    }

    private static User user(UUID id, String email, Role role) {
        var user = new User();
        user.setEmail(email);
        user.setRole(role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private static ResourceRef ref(Vault vault) {
        return new ResourceRef(ResourceType.VAULT, vault.requireId());
    }

    private static ResourceMember member(UUID userId, AccessLevel level) {
        return new ResourceMember(userId, level, null, null);
    }

    @Test
    @DisplayName("only administrators get the overview")
    void overview_notAdmin_isForbidden() {
        var member = new AuthPrincipal(UUID.randomUUID(), "member@example.com", Role.MEMBER);
        var auditor = new AuthPrincipal(UUID.randomUUID(), "auditor@example.com", Role.AUDITOR);

        for (var principal : List.of(member, auditor)) {
            assertThatThrownBy(() -> service.overview(principal))
                    .extracting(exception -> ((ApiException) exception).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN);
        }
        verify(vaultRepository, never()).findAll();
    }

    @Test
    @DisplayName("every vault, archived ones too, sorted by name with owners, members, groups and live secrets")
    void overview_countsOwnersMembersGroupsAndSecrets() {
        UUID ownerId = UUID.randomUUID();
        UUID readerId = UUID.randomUUID();
        UUID colleagueId = UUID.randomUUID();
        UUID auditorId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        var project = vault("Webshop", VaultType.PROJECT, false, ADMIN.userId());
        var archive = vault("archive 2025", VaultType.GENERAL, true, ADMIN.userId());
        when(vaultRepository.findAll()).thenReturn(List.of(project, archive));
        when(secretRepository.countPerVault()).thenReturn(List.of(new Count(project.requireId(), 2)));

        when(accessControl.membersOf(ref(project))).thenReturn(List.of(
                member(ownerId, AccessLevel.MANAGE), member(readerId, AccessLevel.READ)));
        when(accessControl.groupMembersOf(ref(project)))
                .thenReturn(List.of(new ResourceGroupMember(groupId, AccessLevel.READ, null, null)));
        when(groupMembership.memberIdsOf(groupId)).thenReturn(List.of(readerId, colleagueId, auditorId));
        when(accessControl.membersOf(ref(archive))).thenReturn(List.of(member(ownerId, AccessLevel.MANAGE)));
        when(accessControl.groupMembersOf(ref(archive))).thenReturn(List.of());
        when(userRepository.findAllById(any())).thenReturn(List.of(
                user(ownerId, "owner@example.com", Role.PROJECT_OWNER),
                user(readerId, "reader@example.com", Role.MEMBER),
                user(colleagueId, "colleague@example.com", Role.MEMBER),
                user(auditorId, "auditor@example.com", Role.AUDITOR),
                user(ADMIN.userId(), "admin@example.com", Role.ADMINISTRATOR)));

        List<VaultOverviewResponse> overview = service.overview(ADMIN);

        assertThat(overview).extracting(VaultOverviewResponse::name).containsExactly("archive 2025", "Webshop");
        VaultOverviewResponse archived = overview.get(0);
        assertThat(archived.archived()).isTrue();
        assertThat(archived.ownerEmails()).containsExactly("owner@example.com");
        assertThat(archived.memberCount()).isEqualTo(1);
        assertThat(archived.groupCount()).isZero();
        assertThat(archived.secretCount()).isZero();
        VaultOverviewResponse webshop = overview.get(1);
        assertThat(webshop.type()).isEqualTo(VaultType.PROJECT);
        assertThat(webshop.ownerEmails()).containsExactly("owner@example.com");
        assertThat(webshop.memberCount()).as("owner, reader, colleague — the auditor never counts").isEqualTo(3);
        assertThat(webshop.groupCount()).isEqualTo(1);
        assertThat(webshop.secretCount()).isEqualTo(2);
        assertThat(webshop.createdByEmail()).isEqualTo("admin@example.com");
    }

    @Test
    @DisplayName("personal vaults are private: they are not listed, only counted")
    void overview_personalVaults_areOnlyCounted() {
        var personal = vault("Personal of Bob", VaultType.PERSONAL, false, UUID.randomUUID());
        when(vaultRepository.findAll()).thenReturn(List.of(personal));
        when(secretRepository.countPerVault()).thenReturn(List.of());
        when(vaultRepository.countByType(VaultType.PERSONAL)).thenReturn(1L);

        assertThat(service.overview(ADMIN)).isEmpty();
        assertThat(service.personalVaultCount(ADMIN).count()).isEqualTo(1);
        verify(accessControl, never()).membersOf(any());
    }

    @Test
    @DisplayName("only administrators learn how many personal vaults exist")
    void personalVaultCount_notAdmin_isForbidden() {
        var member = new AuthPrincipal(UUID.randomUUID(), "member@example.com", Role.MEMBER);

        assertThatThrownBy(() -> service.personalVaultCount(member))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(vaultRepository, never()).countByType(any());
    }

    @Test
    @DisplayName("a NO_ACCESS grant does not make anyone a member")
    void overview_noAccessGrant_isNoMember() {
        UUID blockedId = UUID.randomUUID();
        var vault = vault("Ops", VaultType.GENERAL, false, ADMIN.userId());
        when(vaultRepository.findAll()).thenReturn(List.of(vault));
        when(secretRepository.countPerVault()).thenReturn(List.of());
        when(accessControl.membersOf(ref(vault))).thenReturn(List.of(member(blockedId, AccessLevel.NO_ACCESS)));
        when(accessControl.groupMembersOf(ref(vault))).thenReturn(List.of());
        when(userRepository.findAllById(any()))
                .thenReturn(List.of(user(ADMIN.userId(), "admin@example.com", Role.ADMINISTRATOR)));

        VaultOverviewResponse row = service.overview(ADMIN).get(0);

        assertThat(row.memberCount()).isZero();
        assertThat(row.ownerEmails()).isEmpty();
        assertThat(row.secretCount()).isZero();
    }
}