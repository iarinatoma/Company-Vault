package com.example.template.access.service;

import static com.example.template.shared.security.AccessLevel.NO_ACCESS;
import static com.example.template.shared.security.AccessLevel.READ;
import static com.example.template.shared.security.AccessLevel.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.model.AccessGrant;
import com.example.template.access.repository.AccessGrantRepository;
import com.example.template.access.repository.GroupAccessGrantRepository;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.group.service.GroupMembership;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccessControl — time-limited access")
class AccessControlExpiryTest {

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
    private static final ResourceRef FOLDER = new ResourceRef(ResourceType.FOLDER, UUID.randomUUID());
    private static final AuthPrincipal MEMBER = new AuthPrincipal(USER_ID, "contractor@example.com", Role.MEMBER);

    private static AccessGrant grant(ResourceRef resource, AccessLevel level, @Nullable Instant expiresAt) {
        var grant = new AccessGrant();
        grant.setUserId(USER_ID);
        grant.setResourceType(resource.type());
        grant.setResourceId(resource.id());
        grant.setAccessLevel(level);
        grant.setExpiresAt(expiresAt);
        return grant;
    }

    private void storedVaultGrant(@Nullable Instant expiresAt) {
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.of(grant(VAULT, WRITE, expiresAt)));
    }

    @Test
    @DisplayName("a grant whose time limit has passed gives no access any more")
    void expiredGrant_isNoAccess() {
        storedVaultGrant(Instant.now().minus(Duration.ofMinutes(1)));

        assertThat(accessControl.levelOf(MEMBER, VAULT)).isEqualTo(NO_ACCESS);
    }

    @Test
    @DisplayName("a grant counts until its time limit")
    void grantBeforeItsLimit_counts() {
        storedVaultGrant(Instant.now().plus(Duration.ofDays(7)));

        assertThat(accessControl.levelOf(MEMBER, VAULT)).isEqualTo(WRITE);
    }

    @Test
    @DisplayName("expired grants are left out of \"which vaults can I see?\" and of the member list")
    void expiredGrant_leftOutOfListings() {
        var expired = grant(VAULT, READ, Instant.now().minus(Duration.ofHours(1)));
        when(accessGrantRepository.findAllByUserIdAndResourceType(USER_ID, ResourceType.VAULT))
                .thenReturn(List.of(expired));
        when(accessGrantRepository.findAllByResourceTypeAndResourceId(VAULT.type(), VAULT.id()))
                .thenReturn(List.of(expired));

        assertThat(accessControl.resourceIdsOf(MEMBER, ResourceType.VAULT, READ)).isEmpty();
        assertThat(accessControl.membersOf(VAULT)).isEmpty();
    }

    @Test
    @DisplayName("granting with a time limit stores it")
    void grantWithLimit_storesIt() {
        Instant until = Instant.now().plus(Duration.ofDays(7));
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.empty());

        accessControl.grant(USER_ID, VAULT, READ, until);

        var saved = ArgumentCaptor.forClass(AccessGrant.class);
        verify(accessGrantRepository).save(saved.capture());
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(until);
    }

    @Test
    @DisplayName("an expired temporary upgrade falls back to the level underneath at once")
    void expiredUpgrade_fallsBack() {
        var upgrade = grant(VAULT, WRITE, Instant.now().minus(Duration.ofMinutes(1)));
        upgrade.setFallbackLevel(READ);
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.of(upgrade));

        assertThat(accessControl.levelOf(MEMBER, VAULT)).isEqualTo(READ);
    }

    @Test
    @DisplayName("a higher level with an end date on top of READ is stored as an upgrade that falls back to READ")
    void grantUpgrade_storesFallback() {
        Instant until = Instant.now().plus(Duration.ofDays(7));
        when(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(USER_ID, VAULT.type(), VAULT.id()))
                .thenReturn(Optional.of(grant(VAULT, READ, null)));

        accessControl.grant(USER_ID, VAULT, WRITE, until);

        var saved = ArgumentCaptor.forClass(AccessGrant.class);
        verify(accessGrantRepository).save(saved.capture());
        assertThat(saved.getValue().getAccessLevel()).isEqualTo(WRITE);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(until);
        assertThat(saved.getValue().getFallbackLevel()).isEqualTo(READ);
    }

    @Test
    @DisplayName("removeExpired turns an expired upgrade back into its base instead of deleting it")
    void removeExpired_restoresTheBase() {
        Instant now = Instant.now();
        var upgrade = grant(VAULT, WRITE, now.minus(Duration.ofMinutes(5)));
        upgrade.setFallbackLevel(READ);
        when(accessGrantRepository.findAllByExpiresAtBefore(now)).thenReturn(List.of(upgrade));

        accessControl.removeExpired(now);

        verify(accessGrantRepository).save(upgrade);
        verify(accessGrantRepository, org.mockito.Mockito.never()).delete(upgrade);
        assertThat(upgrade.getAccessLevel()).isEqualTo(READ);
        assertThat(upgrade.getExpiresAt()).isNull();
        assertThat(upgrade.getFallbackLevel()).isNull();
    }

    @Test
    @DisplayName("removeExpired deletes expired grants; an expired vault grant also looks for grants inside the vault")
    void removeExpired_deletesExpiredGrants() {
        Instant now = Instant.now();
        var expiredVault = grant(VAULT, READ, now.minus(Duration.ofMinutes(5)));
        var expiredFolder = grant(FOLDER, WRITE, now.minus(Duration.ofMinutes(5)));
        when(accessGrantRepository.findAllByExpiresAtBefore(now)).thenReturn(List.of(expiredVault, expiredFolder));

        int removed = accessControl.removeExpired(now);

        assertThat(removed).isEqualTo(2);
        verify(accessGrantRepository).delete(expiredVault);
        verify(accessGrantRepository).delete(expiredFolder);
        verify(folderRepository).findAllByVaultIdOrderByNameAsc(VAULT.id());
    }
}
