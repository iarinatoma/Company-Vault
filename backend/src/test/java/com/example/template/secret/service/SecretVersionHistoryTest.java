package com.example.template.secret.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.service.AccessControl;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.MoveSecretRequest;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.dto.UpdateSecretRequest;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretType;
import com.example.template.secret.model.SecretVersion;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.repository.SecretVersionRepository;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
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

/**
 * Every edit of a secret first keeps its previous content as a version. The fake data-key
 * encryption wraps the plaintext as "enc[vault]:plaintext", so each test can see which content a
 * version holds and with which vault's key it is encrypted.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecretService — version history of edits")
class SecretVersionHistoryTest {

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final UUID OTHER_VAULT_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, VAULT_ID);
    private static final ResourceRef OTHER_VAULT = new ResourceRef(ResourceType.VAULT, OTHER_VAULT_ID);
    private static final AuthPrincipal USER = new AuthPrincipal(UUID.randomUUID(), "user@example.com", Role.MEMBER);
    private static final UUID EARLIER_EDITOR = UUID.randomUUID();
    private static final Instant EARLIER = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private SecretRepository secretRepository;

    @Mock
    private SecretVersionRepository secretVersionRepository;

    @Mock
    private FolderRepository folderRepository;

    @Mock
    private VaultRepository vaultRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private EnvelopeEncryption envelopeEncryption;

    @InjectMocks
    private SecretService service;

    @BeforeEach
    void fakeDataKeyEncryption() {
        lenient().when(envelopeEncryption.encrypt(any(ResourceRef.class), anyString())).thenAnswer(invocation -> {
            ResourceRef vault = invocation.getArgument(0);
            return "enc[" + vault.id() + "]:" + invocation.getArgument(1);
        });
        lenient().when(envelopeEncryption.decrypt(any(ResourceRef.class), anyString())).thenAnswer(invocation -> {
            ResourceRef vault = invocation.getArgument(0);
            String prefix = "enc[" + vault.id() + "]:";
            String ciphertext = invocation.getArgument(1);
            if (!ciphertext.startsWith(prefix)) {
                throw new IllegalStateException("wrong data key");
            }
            return ciphertext.substring(prefix.length());
        });
        lenient().when(vaultRepository.findById(any(UUID.class))).thenReturn(Optional.of(new Vault()));
        lenient().when(accessControl.levelOf(any(), any())).thenReturn(AccessLevel.MANAGE);
    }

    private static String encryptedFor(ResourceRef vault, String plaintext) {
        return "enc[" + vault.id() + "]:" + plaintext;
    }

    /** A LOGIN named "Mail" with value and username, last saved by someone else on 1 December. */
    private Secret storedLogin(String value, String username) {
        var secret = new Secret();
        secret.setVaultId(VAULT_ID);
        secret.setName("Mail");
        secret.setType(SecretType.LOGIN);
        secret.setEncryptedValue(encryptedFor(VAULT, value));
        secret.setEncryptedFields(
                encryptedFor(VAULT, SecretFieldsJson.write(new SecretFields(username, null, List.of()))));
        secret.setUpdatedBy(EARLIER_EDITOR);
        ReflectionTestUtils.setField(secret, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(secret, "createdAt", EARLIER);
        ReflectionTestUtils.setField(secret, "updatedAt", EARLIER);
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        return secret;
    }

    private static UpdateSecretRequest edit(String name, String value, SecretFields fields) {
        return new UpdateSecretRequest(name, value, null, null, null, null, null, fields);
    }

    @Test
    @DisplayName("an edit keeps the previous content as the next version, still encrypted")
    void update_keepsThePreviousContentAsNextVersion() {
        var secret = storedLogin("old-pass", "alice");
        String fieldsBefore = secret.getEncryptedFields();
        when(secretRepository.saveAndFlush(secret)).thenReturn(secret);
        when(secretVersionRepository.findLatestVersionNumber(secret.requireId())).thenReturn(2);

        var request = edit("Mail", "new-pass", new SecretFields("alice", null, List.of()));
        service.update(USER, VAULT_ID, secret.requireId(), request);

        var saved = ArgumentCaptor.forClass(SecretVersion.class);
        verify(secretVersionRepository).save(saved.capture());
        SecretVersion version = saved.getValue();
        assertThat(version.getSecretId()).isEqualTo(secret.requireId());
        assertThat(version.getVersionNumber()).isEqualTo(3);
        assertThat(version.getName()).isEqualTo("Mail");
        assertThat(version.getType()).isEqualTo(SecretType.LOGIN);
        assertThat(version.getEncryptedValue()).isEqualTo(encryptedFor(VAULT, "old-pass"));
        assertThat(version.getEncryptedFields()).isEqualTo(fieldsBefore);
        assertThat(version.getChangedBy()).isEqualTo(EARLIER_EDITOR);
        assertThat(version.getChangedAt()).isEqualTo(EARLIER);
        assertThat(secret.getEncryptedValue()).isEqualTo(encryptedFor(VAULT, "new-pass"));
    }

    @Test
    @DisplayName("renaming alone is a change too and keeps the old name in the history")
    void update_renameOnly_keepsTheOldName() {
        var secret = storedLogin("pass", "alice");
        when(secretRepository.saveAndFlush(secret)).thenReturn(secret);

        service.update(USER, VAULT_ID, secret.requireId(), new UpdateSecretRequest("Mail (old)", ""));

        var saved = ArgumentCaptor.forClass(SecretVersion.class);
        verify(secretVersionRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Mail");
        assertThat(saved.getValue().getVersionNumber()).isEqualTo(1);
        assertThat(secret.getName()).isEqualTo("Mail (old)");
    }

    @Test
    @DisplayName("saving the same value and fields again changes nothing and keeps no version")
    void update_withoutChanges_keepsNoVersion() {
        var secret = storedLogin("pass", "alice");
        String valueBefore = secret.getEncryptedValue();
        String fieldsBefore = secret.getEncryptedFields();
        when(secretRepository.saveAndFlush(secret)).thenReturn(secret);

        var request = edit("Mail", "pass", new SecretFields("alice", null, List.of()));
        service.update(USER, VAULT_ID, secret.requireId(), request);

        verify(secretVersionRepository, never()).save(any());
        verify(envelopeEncryption, never()).encrypt(any(), any());
        assertThat(secret.getEncryptedValue()).isEqualTo(valueBefore);
        assertThat(secret.getEncryptedFields()).isEqualTo(fieldsBefore);
    }

    @Test
    @DisplayName("putting a secret into another folder is no change of its content and keeps no version")
    void update_folderOnly_keepsNoVersion() {
        var secret = storedLogin("pass", "alice");
        UUID folderId = UUID.randomUUID();
        when(folderRepository.existsByIdAndVaultId(folderId, VAULT_ID)).thenReturn(true);
        when(secretRepository.saveAndFlush(secret)).thenReturn(secret);

        service.update(
                USER, VAULT_ID, secret.requireId(), new UpdateSecretRequest("Mail", "", folderId, null, null, null));

        verify(secretVersionRepository, never()).save(any());
        assertThat(secret.getFolderId()).isEqualTo(folderId);
    }

    @Test
    @DisplayName("moving to another vault re-encrypts the old versions with the target vault's data key")
    void move_toOtherVault_reEncryptsTheVersions() {
        var secret = storedLogin("pass", "alice");
        var oldVersion = SecretVersion.snapshotOf(secret);
        oldVersion.setVersionNumber(1);
        oldVersion.setEncryptedValue(encryptedFor(VAULT, "older-pass"));
        when(secretVersionRepository.findAllBySecretIdOrderByVersionNumberDesc(secret.requireId()))
                .thenReturn(List.of(oldVersion));
        when(secretRepository.saveAndFlush(secret)).thenReturn(secret);

        service.move(USER, VAULT_ID, secret.requireId(), new MoveSecretRequest(OTHER_VAULT_ID, null));

        assertThat(oldVersion.getEncryptedValue()).isEqualTo(encryptedFor(OTHER_VAULT, "older-pass"));
        assertThat(oldVersion.getEncryptedFields()).startsWith("enc[" + OTHER_VAULT_ID + "]:").contains("alice");
        assertThat(secret.getEncryptedValue()).isEqualTo(encryptedFor(OTHER_VAULT, "pass"));
    }
}