package com.example.template.secret.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.service.AccessControl;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.event.SecretTrashedEvent;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.model.Vault;
import com.example.template.vault.repository.VaultRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/** Deleting a secret moves it to the trash instead of removing the row. */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecretService.delete (soft delete)")
class SecretSoftDeleteTest {

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final AuthPrincipal MANAGER =
            new AuthPrincipal(UUID.randomUUID(), "manager@example.com", Role.MEMBER);

    @Mock
    private SecretRepository secretRepository;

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

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private SecretService service;

    private Secret liveSecret() {
        var secret = new Secret();
        secret.setVaultId(VAULT_ID);
        secret.setName("Company mail");
        secret.setEncryptedValue("enc-value");
        ReflectionTestUtils.setField(secret, "id", UUID.randomUUID());
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        return secret;
    }

    @Test
    @DisplayName("deleting moves the secret to the trash: the row stays, its grants and share links go")
    void delete_movesTheSecretToTheTrash() {
        var secret = liveSecret();
        UUID secretId = secret.requireId();
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(new Vault()));
        Instant before = Instant.now();

        service.delete(MANAGER, VAULT_ID, secretId);

        assertThat(secret.getDeletedAt()).isNotNull().isAfterOrEqualTo(before);
        assertThat(secret.getDeletedBy()).isEqualTo(MANAGER.userId());
        verify(secretRepository).saveAndFlush(secret);
        verify(secretRepository, never()).delete(any(Secret.class));
        verify(accessControl).revokeAll(new ResourceRef(ResourceType.SECRET, secretId));
        verify(events).publishEvent(new SecretTrashedEvent(secretId, VAULT_ID));
    }

    @Test
    @DisplayName("without MANAGE on the secret nothing is moved to the trash")
    void delete_withoutManage_changesNothing() {
        var secret = liveSecret();
        UUID secretId = secret.requireId();
        doThrow(new ApiException(ErrorCode.FORBIDDEN))
                .when(accessControl)
                .require(MANAGER, new ResourceRef(ResourceType.SECRET, secretId), AccessLevel.MANAGE);

        assertThatThrownBy(() -> service.delete(MANAGER, VAULT_ID, secretId)).isInstanceOf(ApiException.class);

        assertThat(secret.getDeletedAt()).isNull();
        verify(secretRepository, never()).saveAndFlush(any());
        verify(events, never()).publishEvent(any(Object.class));
    }
}