package com.example.template.access.service;

import static com.example.template.shared.security.AccessLevel.MANAGE;
import static com.example.template.shared.security.AccessLevel.NO_ACCESS;
import static com.example.template.shared.security.AccessLevel.READ;
import static com.example.template.shared.security.AccessLevel.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.model.AccessGrant;
import com.example.template.access.repository.AccessGrantRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.example.template.access.model.GroupAccessGrant;
import com.example.template.access.repository.GroupAccessGrantRepository;
import com.example.template.group.service.GroupMembership;
import java.util.Set;
import java.util.List;
import com.example.template.folder.model.Folder;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccessControl")
class AccessControlTest {

    @Mock
    private AccessGrantRepository accessGrantRepository;

    @Mock
    private GroupAccessGrantRepository groupAccessGrantRepository;

    @Mock
    private GroupMembership groupMembership;

    @Mock
    private FolderRepository folderRepository;

    @Mock
    private SecretRepository secretRepository;
    @InjectMocks
    private AccessControl accessControl;

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, UUID.randomUUID());

    private static AuthPrincipal principal(Role role) {
        return new AuthPrincipal(USER_ID, "someone@example.com", role);
    }

    private static AccessGrant grant(AccessLevel level) {
        var grant = new AccessGrant();
        grant.setUserId(USER_ID);
        grant.setResourceType(VAULT.type());
        grant.setResourceId(VAULT.id());
        grant.setAccessLevel(level);
        return grant;
    }

    private void storedGrant(AccessLevel level) {
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.of(grant(level)));
    }

    private void noStoredGrant() {
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.empty());
    }

    @Nested
    @DisplayName("levelOf")
    class LevelOf {

        @Test
        @DisplayName("is NO_ACCESS when the user has no grant on the resource")
        void noGrant_isNoAccess() {
            noStoredGrant();

            assertThat(accessControl.levelOf(principal(Role.MEMBER), VAULT)).isEqualTo(NO_ACCESS);
        }

        @Test
        @DisplayName("is the stored level when the user has a grant")
        void grant_isStoredLevel() {
            storedGrant(WRITE);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), VAULT)).isEqualTo(WRITE);
        }

        @Test
        @DisplayName("is always NO_ACCESS for an auditor, even with a stored grant")
        void auditor_isAlwaysNoAccess() {
            assertThat(accessControl.levelOf(principal(Role.AUDITOR), VAULT)).isEqualTo(NO_ACCESS);
            verify(accessGrantRepository, never()).findByUserIdAndResourceTypeAndResourceId(any(), any(), any());
        }

        @Test
        @DisplayName("gives an administrator no automatic access — admins need a grant too")
        void administrator_withoutGrant_isNoAccess() {
            noStoredGrant();

            assertThat(accessControl.levelOf(principal(Role.ADMINISTRATOR), VAULT)).isEqualTo(NO_ACCESS);
        }
    }

    @Nested
    @DisplayName("require")
    class Require {

        @Test
        @DisplayName("passes when the stored level is exactly the required one")
        void sameLevel_passes() {
            storedGrant(WRITE);

            assertThatCode(() -> accessControl.require(principal(Role.MEMBER), VAULT, WRITE))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("passes when the stored level is higher than required")
        void higherLevel_passes() {
            storedGrant(MANAGE);

            assertThatCode(() -> accessControl.require(principal(Role.MEMBER), VAULT, READ))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("throws FORBIDDEN when the stored level is lower than required")
        void lowerLevel_throwsForbidden() {
            storedGrant(READ);

            assertThatThrownBy(() -> accessControl.require(principal(Role.MEMBER), VAULT, WRITE))
                    .isInstanceOf(ApiException.class)
                    .extracting(exception -> ((ApiException) exception).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN);
        }

        @Test
        @DisplayName("throws FORBIDDEN without any grant — no access to someone else's resource")
        void noGrant_throwsForbidden() {
            noStoredGrant();

            assertThatThrownBy(() -> accessControl.require(principal(Role.MEMBER), VAULT, READ))
                    .isInstanceOf(ApiException.class)
                    .extracting(exception -> ((ApiException) exception).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN);
        }
    }

    @Nested
    @DisplayName("grant and revoke")
    class GrantAndRevoke {

        @Test
        @DisplayName("creates a new grant when the user has none yet")
        void grant_new_isSaved() {
            noStoredGrant();
            var saved = ArgumentCaptor.forClass(AccessGrant.class);

            accessControl.grant(USER_ID, VAULT, MANAGE);

            verify(accessGrantRepository).save(saved.capture());
            assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
            assertThat(saved.getValue().getResourceType()).isEqualTo(ResourceType.VAULT);
            assertThat(saved.getValue().getResourceId()).isEqualTo(VAULT.id());
            assertThat(saved.getValue().getAccessLevel()).isEqualTo(MANAGE);
        }

        @Test
        @DisplayName("replaces the level of an existing grant instead of adding a second row")
        void grant_existing_isUpdated() {
            var existing = grant(READ);
            when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                    .thenReturn(Optional.of(existing));

            accessControl.grant(USER_ID, VAULT, WRITE);

            verify(accessGrantRepository).save(existing);
            assertThat(existing.getAccessLevel()).isEqualTo(WRITE);
        }

        @Test
        @DisplayName("granting NO_ACCESS removes the grant")
        void grant_noAccess_revokes() {
            var existing = grant(WRITE);
            when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                    .thenReturn(Optional.of(existing));

            accessControl.grant(USER_ID, VAULT, NO_ACCESS);

            verify(accessGrantRepository).delete(existing);
            verify(accessGrantRepository, never()).save(any());
        }

        @Test
        @DisplayName("revoking without a grant does nothing")
        void revoke_withoutGrant_doesNothing() {
            noStoredGrant();

            accessControl.revoke(USER_ID, VAULT);

            verify(accessGrantRepository, never()).delete(any());
        }
    }

    
    @Nested
    @DisplayName("resourceIdsOf")
    class ResourceIdsOf {

        @Test
        @DisplayName("returns the resources where the user has at least the minimum level")
        void filtersByMinimumLevel() {
            var readable = grant(READ);
            var other = grant(MANAGE);
            other.setResourceId(UUID.randomUUID());
            when(accessGrantRepository.findAllByUserIdAndResourceType(USER_ID, ResourceType.VAULT))
                    .thenReturn(List.of(readable, other));

            assertThat(accessControl.resourceIdsOf(principal(Role.MEMBER), ResourceType.VAULT, WRITE))
                    .containsExactly(other.getResourceId());
        }

        @Test
        @DisplayName("is empty for an auditor, whatever is stored")
        void auditor_getsNothing() {
            assertThat(accessControl.resourceIdsOf(principal(Role.AUDITOR), ResourceType.VAULT, READ))
                    .isEmpty();
            verify(accessGrantRepository, never()).findAllByUserIdAndResourceType(any(), any());
        }
    }


    @Nested
    @DisplayName("groups")
    class Groups {

        private static final UUID GROUP_ID = UUID.randomUUID();

        private static GroupAccessGrant groupGrant(UUID resourceId, AccessLevel level) {
            var grant = new GroupAccessGrant();
            grant.setGroupId(GROUP_ID);
            grant.setResourceType(ResourceType.VAULT);
            grant.setResourceId(resourceId);
            grant.setAccessLevel(level);
            return grant;
        }

        private void inGroupWith(AccessLevel level) {
            when(groupMembership.groupIdsOf(USER_ID)).thenReturn(Set.of(GROUP_ID));
            when(groupAccessGrantRepository.findAllByGroupIdInAndResourceTypeAndResourceId(
                            Set.of(GROUP_ID), VAULT.type(), VAULT.id()))
                    .thenReturn(List.of(groupGrant(VAULT.id(), level)));
        }

        @Test
        @DisplayName("a group grant alone gives its level")
        void onlyGroupGrant_givesGroupLevel() {
            noStoredGrant();
            inGroupWith(READ);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), VAULT)).isEqualTo(READ);
        }

        @Test
        @DisplayName("the higher of own grant and group grant wins — group higher")
        void groupHigherThanOwn_groupWins() {
            storedGrant(READ);
            inGroupWith(WRITE);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), VAULT)).isEqualTo(WRITE);
        }

        @Test
        @DisplayName("the higher of own grant and group grant wins — own higher")
        void ownHigherThanGroup_ownWins() {
            storedGrant(MANAGE);
            inGroupWith(READ);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), VAULT)).isEqualTo(MANAGE);
        }

        @Test
        @DisplayName("an auditor gets nothing, not even through a group")
        void auditorInGroup_isNoAccess() {
            assertThat(accessControl.levelOf(principal(Role.AUDITOR), VAULT)).isEqualTo(NO_ACCESS);
            verify(groupMembership, never()).groupIdsOf(any());
        }

        @Test
        @DisplayName("vaults reached through a group are listed, filtered by the minimum level")
        void resourceIdsOf_includesGroupGrants() {
            UUID readable = UUID.randomUUID();
            UUID writable = UUID.randomUUID();
            when(accessGrantRepository.findAllByUserIdAndResourceType(USER_ID, ResourceType.VAULT))
                    .thenReturn(List.of());
            when(groupMembership.groupIdsOf(USER_ID)).thenReturn(Set.of(GROUP_ID));
            when(groupAccessGrantRepository.findAllByGroupIdInAndResourceType(Set.of(GROUP_ID), ResourceType.VAULT))
                    .thenReturn(List.of(groupGrant(readable, READ), groupGrant(writable, WRITE)));

            assertThat(accessControl.resourceIdsOf(principal(Role.MEMBER), ResourceType.VAULT, WRITE))
                    .containsExactly(writable);
        }

        @Test
        @DisplayName("granting a group stores a new group grant")
        void grantToGroup_new_isSaved() {
            when(groupAccessGrantRepository.findByGroupIdAndResourceTypeAndResourceId(
                            GROUP_ID, VAULT.type(), VAULT.id()))
                    .thenReturn(Optional.empty());

            accessControl.grantToGroup(GROUP_ID, VAULT, WRITE);

            var saved = ArgumentCaptor.forClass(GroupAccessGrant.class);
            verify(groupAccessGrantRepository).save(saved.capture());
            assertThat(saved.getValue().getGroupId()).isEqualTo(GROUP_ID);
            assertThat(saved.getValue().getAccessLevel()).isEqualTo(WRITE);
        }
    }

    @Nested
    @DisplayName("inheritance and override (vault → folder → secret)")
    class Inheritance {

        private static final ResourceRef FOLDER = new ResourceRef(ResourceType.FOLDER, UUID.randomUUID());
        private static final ResourceRef SECRET = new ResourceRef(ResourceType.SECRET, UUID.randomUUID());

        private void ownGrantOn(ResourceRef resource, AccessLevel level) {
            var grant = new AccessGrant();
            grant.setUserId(USER_ID);
            grant.setResourceType(resource.type());
            grant.setResourceId(resource.id());
            grant.setAccessLevel(level);
            when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, resource.type(), resource.id()))
                    .thenReturn(Optional.of(grant));
        }

        private void noOwnGrantOn(ResourceRef resource) {
            when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, resource.type(), resource.id()))
                    .thenReturn(Optional.empty());
        }

        private void folderLiesInVault() {
            var folder = new Folder();
            folder.setVaultId(VAULT.id());
            when(folderRepository.findById(FOLDER.id())).thenReturn(Optional.of(folder));
        }

        private void secretLiesIn(@org.jspecify.annotations.Nullable UUID folderId) {
            var secret = new Secret();
            secret.setVaultId(VAULT.id());
            secret.setFolderId(folderId);
            when(secretRepository.findById(SECRET.id())).thenReturn(Optional.of(secret));
        }

        @Test
        @DisplayName("a folder without its own grant inherits the vault level")
        void folder_withoutGrant_inheritsVault() {
            noOwnGrantOn(FOLDER);
            folderLiesInVault();
            ownGrantOn(VAULT, WRITE);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), FOLDER)).isEqualTo(WRITE);
        }

        @Test
        @DisplayName("a grant on the folder overrides the vault — even when it is lower")
        void folderGrant_overridesVault_evenLower() {
            ownGrantOn(FOLDER, READ);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), FOLDER)).isEqualTo(READ);
            verify(folderRepository, never()).findById(any());
        }

        @Test
        @DisplayName("an explicit NO_ACCESS on the folder hides it from someone with vault access")
        void folderNoAccess_hidesFolder() {
            ownGrantOn(FOLDER, NO_ACCESS);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), FOLDER)).isEqualTo(NO_ACCESS);
        }

        @Test
        @DisplayName("a secret in a folder inherits the folder level, which inherits the vault")
        void secretInFolder_inheritsThroughFolder() {
            noOwnGrantOn(SECRET);
            secretLiesIn(FOLDER.id());
            noOwnGrantOn(FOLDER);
            folderLiesInVault();
            ownGrantOn(VAULT, MANAGE);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), SECRET)).isEqualTo(MANAGE);
        }

        @Test
        @DisplayName("a secret outside any folder inherits the vault directly")
        void secretWithoutFolder_inheritsVault() {
            noOwnGrantOn(SECRET);
            secretLiesIn(null);
            ownGrantOn(VAULT, READ);

            assertThat(accessControl.levelOf(principal(Role.MEMBER), SECRET)).isEqualTo(READ);
        }

        @Test
        @DisplayName("a group grant on the folder overrides the user's own vault grant")
        void groupGrantOnFolder_overridesOwnVaultGrant() {
            UUID groupId = UUID.randomUUID();
            noOwnGrantOn(FOLDER);
            when(groupMembership.groupIdsOf(USER_ID)).thenReturn(Set.of(groupId));
            var groupGrant = new GroupAccessGrant();
            groupGrant.setGroupId(groupId);
            groupGrant.setResourceType(FOLDER.type());
            groupGrant.setResourceId(FOLDER.id());
            groupGrant.setAccessLevel(READ);
            when(groupAccessGrantRepository.findAllByGroupIdInAndResourceTypeAndResourceId(
                            Set.of(groupId), FOLDER.type(), FOLDER.id()))
                    .thenReturn(List.of(groupGrant));

            assertThat(accessControl.levelOf(principal(Role.MEMBER), FOLDER)).isEqualTo(READ);
        }

        @Test
        @DisplayName("NO_ACCESS on a folder is stored as an override; on a vault it removes the grant")
        void grantNoAccess_storedOnFolder_removedOnVault() {
            noOwnGrantOn(FOLDER);
            accessControl.grant(USER_ID, FOLDER, NO_ACCESS);
            var saved = ArgumentCaptor.forClass(AccessGrant.class);
            verify(accessGrantRepository).save(saved.capture());
            assertThat(saved.getValue().getAccessLevel()).isEqualTo(NO_ACCESS);

            noStoredGrant();
            accessControl.grant(USER_ID, VAULT, NO_ACCESS);
            verify(accessGrantRepository, never()).delete(any());
        }

        
        @Test
        @DisplayName("removing a user from a vault also drops their grants on its folders and secrets")
        void revokeInside_dropsFolderAndSecretGrants() {
            var folder = new Folder();
            ReflectionTestUtils.setField(folder, "id", FOLDER.id());
            var secret = new Secret();
            ReflectionTestUtils.setField(secret, "id", SECRET.id());
            when(folderRepository.findAllByVaultIdOrderByNameAsc(VAULT.id())).thenReturn(List.of(folder));
            when(secretRepository.findAllByVaultIdOrderByNameAsc(VAULT.id())).thenReturn(List.of(secret));
            ownGrantOn(FOLDER, WRITE);
            ownGrantOn(SECRET, READ);

            accessControl.revokeInside(USER_ID, VAULT.id());

            verify(accessGrantRepository, org.mockito.Mockito.times(2)).delete(any(AccessGrant.class));
        }

        @Test
        @DisplayName("removing a user from a vault also drops their grants on secrets in the trash")
        void revokeInside_dropsGrantsOfTrashedSecrets() {
            var trashed = new Secret();
            ReflectionTestUtils.setField(trashed, "id", SECRET.id());
            when(secretRepository.findTrashByVaultId(VAULT.id())).thenReturn(List.of(trashed));
            ownGrantOn(SECRET, READ);

            accessControl.revokeInside(USER_ID, VAULT.id());

            verify(accessGrantRepository).delete(any(AccessGrant.class));
        }
    }
}