package com.example.template.secret.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.service.AccessControl;
import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretType;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.config.TrashProperties;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.model.Vault;
import com.example.template.vault.repository.VaultRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("SecretTrashService")
class SecretTrashServiceTest {

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, VAULT_ID);
    private static final AuthPrincipal MANAGER =
            new AuthPrincipal(UUID.randomUUID(), "manager@example.com", Role.MEMBER);
    private static final Duration RETENTION = Duration.ofDays(30);

    @Mock
    private SecretRepository secretRepository;

    @Mock
    private VaultRepository vaultRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private AuditEventPublisher auditEvents;

    private SecretTrashService service;

    @BeforeEach
    void setUp() {
        service = new SecretTrashService(
                secretRepository, vaultRepository, userRepository, accessControl,
                new TrashProperties(RETENTION), auditEvents);
    }

    private static Secret trashed(String name, Instant deletedAt, UUID deletedBy) {
        var secret = new Secret();
        secret.setVaultId(VAULT_ID);
        secret.setName(name);
        secret.setType(SecretType.LOGIN);
        secret.setEncryptedValue("enc-value");
        secret.setDeletedAt(deletedAt);
        secret.setDeletedBy(deletedBy);
        ReflectionTestUtils.setField(secret, "id", UUID.randomUUID());
        return secret;
    }

    private void vaultArchived(boolean archived) {
        var vault = new Vault();
        vault.setArchived(archived);
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(vault));
    }

    private void withoutManage() {
        doThrow(new ApiException(ErrorCode.FORBIDDEN))
                .when(accessControl)
                .require(MANAGER, VAULT, AccessLevel.MANAGE);
    }

    private void verifyAudited(AuditAction action, UUID secretId, String details) {
        verify(auditEvents)
                .publish(MANAGER.userId(), MANAGER.email(), action, ResourceType.SECRET, secretId, VAULT_ID, details);
    }

    private static ErrorCode codeOf(Throwable exception) {
        return ((ApiException) exception).errorCode();
    }

    @Test
    @DisplayName("the trash needs MANAGE on the vault and says who deleted what and when it goes for good")
    void list_showsWhoDeletedAndWhenItIsPurged() {
        Instant deletedAt = Instant.parse("2026-12-15T10:00:00Z");
        var secret = trashed("Old mail", deletedAt, MANAGER.userId());
        var user = new User();
        user.setEmail(MANAGER.email());
        ReflectionTestUtils.setField(user, "id", MANAGER.userId());
        when(secretRepository.findTrashByVaultId(VAULT_ID)).thenReturn(List.of(secret));
        when(userRepository.findAllById(List.of(MANAGER.userId()))).thenReturn(List.of(user));

        var trash = service.list(MANAGER, VAULT_ID);

        verify(accessControl).require(MANAGER, VAULT, AccessLevel.MANAGE);
        assertThat(trash).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(secret.requireId());
            assertThat(item.name()).isEqualTo("Old mail");
            assertThat(item.deletedByEmail()).isEqualTo(MANAGER.email());
            assertThat(item.deletedAt()).isEqualTo(deletedAt);
            assertThat(item.purgeAt()).isEqualTo(deletedAt.plus(RETENTION));
        });
    }

    @Test
    @DisplayName("without MANAGE on the vault the trash stays closed")
    void list_withoutManage_isForbidden() {
        withoutManage();

        assertThatThrownBy(() -> service.list(MANAGER, VAULT_ID))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(secretRepository, never()).findTrashByVaultId(any());
    }

    @Test
    @DisplayName("restoring takes the secret out of this vault's trash")
    void restore_takesTheSecretOutOfTheTrash() {
        UUID secretId = UUID.randomUUID();
        vaultArchived(false);
        when(secretRepository.restoreFromTrash(eq(secretId), eq(VAULT_ID), eq(MANAGER.userId()), any()))
                .thenReturn(1);

        service.restore(MANAGER, VAULT_ID, secretId);

        verify(accessControl).require(MANAGER, VAULT, AccessLevel.MANAGE);
        verify(secretRepository).restoreFromTrash(eq(secretId), eq(VAULT_ID), eq(MANAGER.userId()), any());
        verifyAudited(AuditAction.SECRET_UPDATED, secretId, "secret restored from the trash");
    }

    @Test
    @DisplayName("a secret that is not in this vault's trash cannot be restored or deleted for good")
    void restoreAndDelete_unknownSecret_isNotFound() {
        UUID secretId = UUID.randomUUID();
        vaultArchived(false);
        when(secretRepository.restoreFromTrash(eq(secretId), eq(VAULT_ID), any(), any())).thenReturn(0);
        when(secretRepository.deleteFromTrash(secretId, VAULT_ID)).thenReturn(0);

        assertThatThrownBy(() -> service.restore(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.SECRET_NOT_FOUND);
        assertThatThrownBy(() -> service.deleteForGood(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.SECRET_NOT_FOUND);
    }

    @Test
    @DisplayName("an archived vault is read-only: nothing is restored or deleted from its trash")
    void restoreAndDelete_inArchivedVault_areRefused() {
        UUID secretId = UUID.randomUUID();
        vaultArchived(true);

        assertThatThrownBy(() -> service.restore(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.VAULT_ARCHIVED);
        assertThatThrownBy(() -> service.deleteForGood(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.VAULT_ARCHIVED);
        verify(secretRepository, never()).restoreFromTrash(any(), any(), any(), any());
        verify(secretRepository, never()).deleteFromTrash(any(), any());
    }

    @Test
    @DisplayName("without MANAGE nothing is restored or deleted for good")
    void restoreAndDelete_withoutManage_areForbidden() {
        UUID secretId = UUID.randomUUID();
        withoutManage();

        assertThatThrownBy(() -> service.restore(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> service.deleteForGood(MANAGER, VAULT_ID, secretId))
                .extracting(SecretTrashServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(secretRepository, never()).restoreFromTrash(any(), any(), any(), any());
        verify(secretRepository, never()).deleteFromTrash(any(), any());
    }

    @Test
    @DisplayName("deleting for good removes the secret from the trash")
    void deleteForGood_removesTheSecret() {
        UUID secretId = UUID.randomUUID();
        vaultArchived(false);
        when(secretRepository.deleteFromTrash(secretId, VAULT_ID)).thenReturn(1);

        service.deleteForGood(MANAGER, VAULT_ID, secretId);

        verify(secretRepository).deleteFromTrash(secretId, VAULT_ID);
        verify(accessControl).revokeAll(new ResourceRef(ResourceType.SECRET, secretId));
        verifyAudited(AuditAction.SECRET_DELETED, secretId, "secret deleted for good from the trash");
    }

    @Test
    @DisplayName("the nightly job deletes what has been in the trash longer than the retention period")
    void deleteExpired_usesTheRetentionPeriod() {
        UUID secretId = UUID.randomUUID();
        when(secretRepository.findIdsTrashedBefore(any())).thenReturn(List.of(secretId));
        when(secretRepository.deleteTrashedBefore(any())).thenReturn(1);
        Instant before = Instant.now();

        service.deleteExpired();

        var cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(secretRepository).deleteTrashedBefore(cutoff.capture());
        verify(accessControl).revokeAll(new ResourceRef(ResourceType.SECRET, secretId));
        assertThat(cutoff.getValue())
                .isAfterOrEqualTo(before.minus(RETENTION))
                .isBeforeOrEqualTo(Instant.now().minus(RETENTION));
    }
}