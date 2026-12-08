package com.example.template.access.service;

import static com.example.template.shared.security.AccessLevel.MANAGE;
import static com.example.template.shared.security.AccessLevel.NO_ACCESS;
import static com.example.template.shared.security.AccessLevel.READ;
import static com.example.template.shared.security.AccessLevel.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.example.template.access.dto.EffectiveAccess;
import com.example.template.access.model.AccessGrant;
import com.example.template.access.model.GroupAccessGrant;
import com.example.template.access.repository.AccessGrantRepository;
import com.example.template.access.repository.GroupAccessGrantRepository;
import com.example.template.folder.model.Folder;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.group.service.GroupMembership;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccessControl.whoCanReach")
class AccessControlWhoCanReachTest {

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

    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, UUID.randomUUID());
    private static final ResourceRef FOLDER = new ResourceRef(ResourceType.FOLDER, UUID.randomUUID());
    private static final ResourceRef SECRET = new ResourceRef(ResourceType.SECRET, UUID.randomUUID());
    private static final UUID MANAGER = UUID.randomUUID();
    private static final UUID READER = UUID.randomUUID();
    private static final UUID COLLEAGUE = UUID.randomUUID();
    private static final UUID GROUP = UUID.randomUUID();

    private static AccessGrant userGrant(UUID userId, ResourceRef resource, AccessLevel level) {
        var grant = new AccessGrant();
        grant.setUserId(userId);
        grant.setResourceType(resource.type());
        grant.setResourceId(resource.id());
        grant.setAccessLevel(level);
        return grant;
    }

    private static GroupAccessGrant groupGrant(UUID groupId, ResourceRef resource, AccessLevel level) {
        var grant = new GroupAccessGrant();
        grant.setGroupId(groupId);
        grant.setResourceType(resource.type());
        grant.setResourceId(resource.id());
        grant.setAccessLevel(level);
        return grant;
    }

    private void userGrantsOn(ResourceRef resource, AccessGrant... grants) {
        when(accessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()))
                .thenReturn(List.of(grants));
    }

    private void groupGrantsOn(ResourceRef resource, GroupAccessGrant... grants) {
        when(groupAccessGrantRepository.findAllByResourceTypeAndResourceId(resource.type(), resource.id()))
                .thenReturn(List.of(grants));
    }

    /** Only the colleague is in the group. */
    private void colleagueIsInGroup() {
        when(groupMembership.memberIdsOf(GROUP)).thenReturn(List.of(COLLEAGUE));
        when(groupMembership.groupIdsOf(any()))
                .thenAnswer(call -> COLLEAGUE.equals(call.getArgument(0)) ? Set.of(GROUP) : Set.of());
    }

    @Test
    @DisplayName("walks secret → folder → vault: vault manager, group on the folder; an override to NO_ACCESS is left out")
    void secretInFolder_listsEffectiveLevelsAndSources() {
        var secret = new Secret();
        secret.setVaultId(VAULT.id());
        secret.setFolderId(FOLDER.id());
        when(secretRepository.findById(SECRET.id())).thenReturn(Optional.of(secret));
        var folder = new Folder();
        folder.setVaultId(VAULT.id());
        when(folderRepository.findById(FOLDER.id())).thenReturn(Optional.of(folder));
        userGrantsOn(SECRET);
        groupGrantsOn(SECRET);
        userGrantsOn(FOLDER, userGrant(READER, FOLDER, NO_ACCESS));
        groupGrantsOn(FOLDER, groupGrant(GROUP, FOLDER, READ));
        userGrantsOn(VAULT, userGrant(MANAGER, VAULT, MANAGE), userGrant(READER, VAULT, READ));
        groupGrantsOn(VAULT);
        colleagueIsInGroup();

        var result = accessControl.whoCanReach(SECRET);

        assertThat(result)
                .containsExactlyInAnyOrder(
                        new EffectiveAccess(MANAGER, MANAGE, VAULT, null),
                        new EffectiveAccess(COLLEAGUE, READ, FOLDER, GROUP));
    }

    @Test
    @DisplayName("on the same level the higher of own and group grant wins, and the group is named")
    void sameLevel_groupHigherThanOwn_groupWins() {
        userGrantsOn(VAULT, userGrant(COLLEAGUE, VAULT, READ));
        groupGrantsOn(VAULT, groupGrant(GROUP, VAULT, WRITE));
        colleagueIsInGroup();

        var result = accessControl.whoCanReach(VAULT);

        assertThat(result).containsExactly(new EffectiveAccess(COLLEAGUE, WRITE, VAULT, GROUP));
    }

    @Test
    @DisplayName("an own grant at least as high as the group's counts as the user's own")
    void sameLevel_ownAtLeastGroup_isOwn() {
        userGrantsOn(VAULT, userGrant(COLLEAGUE, VAULT, WRITE));
        groupGrantsOn(VAULT, groupGrant(GROUP, VAULT, WRITE));
        colleagueIsInGroup();

        var result = accessControl.whoCanReach(VAULT);

        assertThat(result).containsExactly(new EffectiveAccess(COLLEAGUE, WRITE, VAULT, null));
    }
}