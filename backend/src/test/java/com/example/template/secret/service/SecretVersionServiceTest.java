package com.example.template.secret.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.template.access.service.AccessControl;
import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.dto.SecretVersionResponse;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretType;
import com.example.template.secret.model.SecretVersion;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.repository.SecretVersionRepository;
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
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** Listing, opening and restoring earlier versions, with the same fake encryption as the edits. */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecretVersionService")
class SecretVersionServiceTest {

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, VAULT_ID);
    private static final AuthPrincipal USER = new AuthPrincipal(UUID.randomUUID(), "user@example.com", Role.MEMBER);
    private static final UUID EDITOR_ID = UUID.randomUUID();

    @Mock
    private SecretRepository secretRepository;

    @Mock
    private SecretVersionRepository secretVersionRepository;

    @Mock
    private VaultRepository vaultRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private EnvelopeEncryption envelopeEncryption;

    @Mock
    private AuditEventPublisher auditEvents;

    @InjectMocks
    private SecretVersionService service;

    @BeforeEach
    void fakeDataKeyEncryption() {
        lenient().when(envelopeEncryption.decrypt(any(ResourceRef.class), anyString())).thenAnswer(invocation -> {
            ResourceRef vault = invocation.getArgument(0);
            String prefix = "enc[" + vault.id() + "]:";
            String ciphertext = invocation.getArgument(1);
            if (!ciphertext.startsWith(prefix)) {
                throw new IllegalStateException("wrong data key");
            }
            return ciphertext.substring(prefix.length());
        });
    }

    private static String encrypted(String plaintext) {
        return "enc[" + VAULT_ID + "]:" + plaintext;
    }

    /** The live secret "Mail" with the given value, found in the vault. */
    private Secret storedSecret(String name, String value) {
        var secret = new Secret();
        secret.setVaultId(VAULT_ID);
        secret.setName(name);
        secret.setType(SecretType.API_KEY);
        secret.setEncryptedValue(encrypted(value));
        secret.setUpdatedBy(EDITOR_ID);
        ReflectionTestUtils.setField(secret, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(secret, "createdAt", Instant.parse("2026-12-01T10:00:00Z"));
        ReflectionTestUtils.setField(secret, "updatedAt", Instant.parse("2026-12-10T10:00:00Z"));
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        return secret;
    }

    /** A saved earlier version of the secret with another name and value. */
    private static SecretVersion versionOf(Secret secret, int number, String name, String value) {
        var version = SecretVersion.snapshotOf(secret);
        version.setVersionNumber(number);
        version.setName(name);
        version.setEncryptedValue(encrypted(value));
        ReflectionTestUtils.setField(version, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(version, "createdAt", Instant.parse("2026-12-12T10:00:00Z"));
        ReflectionTestUtils.setField(version, "updatedAt", Instant.parse("2026-12-12T10:00:00Z"));
        return version;
    }

    private void versionFound(Secret secret, SecretVersion version) {
        when(secretVersionRepository.findByIdAndSecretId(version.requireId(), secret.requireId()))
                .thenReturn(Optional.of(version));
    }

    private void denied(AccessLevel level) {
        doThrow(new ApiException(ErrorCode.FORBIDDEN))
                .when(accessControl)
                .require(eq(USER), any(ResourceRef.class), eq(level));
    }

    private void verifyAudited(AuditAction action, UUID secretId, String details) {
        verify(auditEvents)
                .publish(USER.userId(), USER.email(), action, ResourceType.SECRET, secretId, VAULT_ID, details);
    }

    private static ErrorCode codeOf(Throwable exception) {
        return ((ApiException) exception).errorCode();
    }

    @Test
    @DisplayName("listing needs READ and shows the versions newest first with who saved them, never values")
    void list_returnsVersionsNewestFirst() {
        var secret = storedSecret("Mail", "pass-3");
        var v2 = versionOf(secret, 2, "Mail", "pass-2");
        var v1 = versionOf(secret, 1, "Old mail", "pass-1");
        when(secretVersionRepository.findAllBySecretIdOrderByVersionNumberDesc(secret.requireId()))
                .thenReturn(List.of(v2, v1));
        var editor = new User();
        editor.setEmail("editor@example.com");
        ReflectionTestUtils.setField(editor, "id", EDITOR_ID);
        when(userRepository.findAllById(List.of(EDITOR_ID))).thenReturn(List.of(editor));

        var versions = service.list(USER, VAULT_ID, secret.requireId());

        verify(accessControl).require(USER, new ResourceRef(ResourceType.SECRET, secret.requireId()), AccessLevel.READ);
        assertThat(versions).extracting(SecretVersionResponse::versionNumber).containsExactly(2, 1);
        assertThat(versions).extracting(SecretVersionResponse::name).containsExactly("Mail", "Old mail");
        assertThat(versions).extracting(SecretVersionResponse::changedByEmail).containsOnly("editor@example.com");
        verify(envelopeEncryption, never()).decrypt(any(), any());
    }

    @Test
    @DisplayName("without READ on the secret its versions stay hidden")
    void list_withoutRead_isForbidden() {
        var secret = storedSecret("Mail", "pass");
        denied(AccessLevel.READ);

        assertThatThrownBy(() -> service.list(USER, VAULT_ID, secret.requireId()))
                .extracting(SecretVersionServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(secretVersionRepository, never()).findAllBySecretIdOrderByVersionNumberDesc(any());
    }

    @Test
    @DisplayName("a secret in the trash (or unknown) has no reachable versions")
    void list_secretNotLive_isNotFound() {
        UUID trashed = UUID.randomUUID();
        when(secretRepository.findByIdAndVaultId(trashed, VAULT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.list(USER, VAULT_ID, trashed))
                .extracting(SecretVersionServiceTest::codeOf)
                .isEqualTo(ErrorCode.SECRET_NOT_FOUND);
    }

    @Test
    @DisplayName("opening a version decrypts its old value and fields with the vault's data key")
    void reveal_decryptsTheOldValue() {
        var secret = storedSecret("Mail", "new-pass");
        var version = versionOf(secret, 1, "Mail", "old-pass");
        version.setEncryptedFields(encrypted(SecretFieldsJson.write(new SecretFields("alice", null, List.of()))));
        versionFound(secret, version);

        var revealed = service.reveal(USER, VAULT_ID, secret.requireId(), version.requireId());

        assertThat(revealed.value()).isEqualTo("old-pass");
        assertThat(revealed.fields().username()).isEqualTo("alice");
        verify(envelopeEncryption).decrypt(VAULT, encrypted("old-pass"));
        verifyAudited(AuditAction.SECRET_VIEWED, secret.requireId(), "version 1 viewed");
    }

    @Test
    @DisplayName("a version of another secret is not found through this secret")
    void reveal_versionOfAnotherSecret_isNotFound() {
        var secret = storedSecret("Mail", "pass");
        UUID foreignVersion = UUID.randomUUID();
        when(secretVersionRepository.findByIdAndSecretId(foreignVersion, secret.requireId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reveal(USER, VAULT_ID, secret.requireId(), foreignVersion))
                .extracting(SecretVersionServiceTest::codeOf)
                .isEqualTo(ErrorCode.SECRET_VERSION_NOT_FOUND);
    }

    @Test
    @DisplayName("restoring copies the version back and keeps the current content as the newest version")
    void restore_copiesBack_andKeepsTheCurrentContent() {
        var secret = storedSecret("Mail", "new-pass");
        var version = versionOf(secret, 1, "Old mail", "old-pass");
        versionFound(secret, version);
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(new Vault()));
        when(secretVersionRepository.findLatestVersionNumber(secret.requireId())).thenReturn(1);

        service.restore(USER, VAULT_ID, secret.requireId(), version.requireId());

        verify(accessControl)
                .require(USER, new ResourceRef(ResourceType.SECRET, secret.requireId()), AccessLevel.WRITE);
        assertThat(secret.getName()).isEqualTo("Old mail");
        assertThat(secret.getEncryptedValue()).isEqualTo(encrypted("old-pass"));
        assertThat(secret.getUpdatedBy()).isEqualTo(USER.userId());
        var saved = ArgumentCaptor.forClass(SecretVersion.class);
        verify(secretVersionRepository).save(saved.capture());
        assertThat(saved.getValue().getVersionNumber()).isEqualTo(2);
        assertThat(saved.getValue().getName()).isEqualTo("Mail");
        assertThat(saved.getValue().getEncryptedValue()).isEqualTo(encrypted("new-pass"));
        verify(secretRepository).saveAndFlush(secret);
        verifyAudited(AuditAction.SECRET_UPDATED, secret.requireId(), "restored version 1");
    }

    @Test
    @DisplayName("restoring a version the secret already has changes nothing")
    void restore_sameContent_changesNothing() {
        var secret = storedSecret("Mail", "pass");
        var version = versionOf(secret, 1, "Mail", "pass");
        versionFound(secret, version);
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(new Vault()));

        service.restore(USER, VAULT_ID, secret.requireId(), version.requireId());

        verify(secretVersionRepository, never()).save(any());
        verify(secretRepository, never()).saveAndFlush(any());
        assertThat(secret.getUpdatedBy()).isEqualTo(EDITOR_ID);
        verifyNoInteractions(auditEvents);
    }

    @Test
    @DisplayName("restoring needs WRITE — a reader can look but not restore")
    void restore_withoutWrite_isForbidden() {
        var secret = storedSecret("Mail", "new-pass");
        denied(AccessLevel.WRITE);

        assertThatThrownBy(() -> service.restore(USER, VAULT_ID, secret.requireId(), UUID.randomUUID()))
                .extracting(SecretVersionServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(secret.getEncryptedValue()).isEqualTo(encrypted("new-pass"));
        verify(secretVersionRepository, never()).save(any());
    }

    @Test
    @DisplayName("nothing can be restored in an archived vault")
    void restore_inArchivedVault_isRejected() {
        var secret = storedSecret("Mail", "new-pass");
        var archived = new Vault();
        archived.setArchived(true);
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(archived));

        assertThatThrownBy(() -> service.restore(USER, VAULT_ID, secret.requireId(), UUID.randomUUID()))
                .extracting(SecretVersionServiceTest::codeOf)
                .isEqualTo(ErrorCode.VAULT_ARCHIVED);
        verify(secretVersionRepository, never()).save(any());
        verify(secretRepository, never()).saveAndFlush(any());
    }
}