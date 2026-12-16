package com.example.template.share.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.access.service.AccessControl;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.event.SecretTrashedEvent;
import com.example.template.secret.model.Secret;
import com.example.template.secret.model.SecretType;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.service.SecretFieldsJson;
import com.example.template.share.dto.CreateShareLinkRequest;
import com.example.template.share.dto.RedeemShareLinkRequest;
import com.example.template.share.dto.ShareLinkResponse;
import com.example.template.share.dto.SharedSecretResponse;
import com.example.template.share.model.ShareLink;
import com.example.template.share.repository.ShareLinkRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("ShareLinkService")
class ShareLinkServiceTest {

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, VAULT_ID);
    private static final AuthPrincipal MANAGER =
            new AuthPrincipal(UUID.randomUUID(), "manager@example.com", Role.MEMBER);

    @Mock
    private ShareLinkRepository shareLinkRepository;

    @Mock
    private SecretRepository secretRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private EnvelopeEncryption envelopeEncryption;

    @InjectMocks
    private ShareLinkService service;

    private static void stored(Object entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(entity, "createdAt", Instant.now());
        ReflectionTestUtils.setField(entity, "updatedAt", Instant.now());
    }

    private static Secret storedSecret() {
        var secret = new Secret();
        secret.setVaultId(VAULT_ID);
        secret.setName("Company mail");
        secret.setType(SecretType.LOGIN);
        secret.setEncryptedValue("enc-value");
        secret.setEncryptedFields("enc-fields");
        stored(secret);
        return secret;
    }

    private static ShareLink storedLink(UUID secretId, int maxViews, int viewCount, Instant expiresAt) {
        var link = new ShareLink();
        link.setSecretId(secretId);
        link.setTokenHash("hash-" + UUID.randomUUID());
        link.setMaxViews(maxViews);
        link.setViewCount(viewCount);
        link.setExpiresAt(expiresAt);
        stored(link);
        return link;
    }

    private static ErrorCode codeOf(Throwable exception) {
        return ((ApiException) exception).errorCode();
    }

    private void savesAsIs() {
        when(shareLinkRepository.save(any(ShareLink.class))).thenAnswer(invocation -> {
            ShareLink saved = invocation.getArgument(0);
            stored(saved);
            return saved;
        });
    }

    @Test
    @DisplayName("creating needs MANAGE and stores only the hash of the token, never the token")
    void create_storesOnlyTheHashOfTheToken() {
        var secret = storedSecret();
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        savesAsIs();
        Instant before = Instant.now();

        var created = service.create(MANAGER, VAULT_ID, secret.requireId(), new CreateShareLinkRequest(60, 2));

        verify(accessControl).require(MANAGER, VAULT, AccessLevel.MANAGE);
        var saved = ArgumentCaptor.forClass(ShareLink.class);
        verify(shareLinkRepository).save(saved.capture());
        assertThat(created.token()).hasSize(43);
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(ShareLinkService.sha256Hex(created.token()))
                .isNotEqualTo(created.token());
        assertThat(saved.getValue().getMaxViews()).isEqualTo(2);
        assertThat(saved.getValue().getViewCount()).isZero();
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(MANAGER.userId());
        assertThat(saved.getValue().getExpiresAt())
                .isAfterOrEqualTo(before.plus(Duration.ofMinutes(60)))
                .isBefore(before.plus(Duration.ofMinutes(61)));
    }

    @Test
    @DisplayName("every link gets its own random token")
    void create_tokensAreRandom() {
        var secret = storedSecret();
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        savesAsIs();

        var first = service.create(MANAGER, VAULT_ID, secret.requireId(), new CreateShareLinkRequest(60, 1));
        var second = service.create(MANAGER, VAULT_ID, secret.requireId(), new CreateShareLinkRequest(60, 1));

        assertThat(first.token()).isNotEqualTo(second.token());
    }

    @Test
    @DisplayName("without MANAGE nobody can share, and nothing is stored")
    void create_withoutManage_isForbidden() {
        UUID secretId = UUID.randomUUID();
        doThrow(new ApiException(ErrorCode.FORBIDDEN))
                .when(accessControl)
                .require(MANAGER, VAULT, AccessLevel.MANAGE);

        assertThatThrownBy(() -> service.create(MANAGER, VAULT_ID, secretId, new CreateShareLinkRequest(60, 1)))
                .extracting(ShareLinkServiceTest::codeOf)
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(shareLinkRepository, never()).save(any());
    }

    @Test
    @DisplayName("a secret of another vault cannot be shared through this vault")
    void create_secretOfAnotherVault_isNotFound() {
        UUID secretId = UUID.randomUUID();
        when(secretRepository.findByIdAndVaultId(secretId, VAULT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(MANAGER, VAULT_ID, secretId, new CreateShareLinkRequest(60, 1)))
                .extracting(ShareLinkServiceTest::codeOf)
                .isEqualTo(ErrorCode.SECRET_NOT_FOUND);
        verify(shareLinkRepository, never()).save(any());
    }

    @Test
    @DisplayName("opening a link uses one view and returns the decrypted value and fields")
    void redeem_usesOneViewAndDecrypts() {
        var secret = storedSecret();
        var link = storedLink(secret.requireId(), 3, 1, Instant.now().plus(Duration.ofHours(1)));
        String tokenHash = ShareLinkService.sha256Hex("the-token");
        when(shareLinkRepository.consumeView(eq(tokenHash), any(Instant.class))).thenReturn(1);
        when(shareLinkRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(link));
        when(secretRepository.findById(secret.requireId())).thenReturn(Optional.of(secret));
        when(envelopeEncryption.decrypt(VAULT, "enc-value")).thenReturn("pa55word");
        when(envelopeEncryption.decrypt(VAULT, "enc-fields"))
                .thenReturn(SecretFieldsJson.write(new SecretFields("alice", null, List.of())));

        var shared = service.redeem(new RedeemShareLinkRequest("the-token"));

        assertThat(shared.name()).isEqualTo("Company mail");
        assertThat(shared.type()).isEqualTo(SecretType.LOGIN);
        assertThat(shared.value()).isEqualTo("pa55word");
        assertThat(shared.fields().username()).isEqualTo("alice");
        assertThat(shared.remainingViews()).isEqualTo(2);
    }

    @Test
    @DisplayName("an unknown, expired or used-up link is invalid and decrypts nothing")
    void redeem_unusableLink_isInvalid() {
        when(shareLinkRepository.consumeView(any(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.redeem(new RedeemShareLinkRequest("guessed-token")))
                .extracting(ShareLinkServiceTest::codeOf)
                .isEqualTo(ErrorCode.SHARE_LINK_INVALID);
        verify(secretRepository, never()).findById(any());
        verify(envelopeEncryption, never()).decrypt(any(), any());
    }

    @Test
    @DisplayName("the list shows which links still open, without any token")
    void list_marksUsedUpAndExpiredLinksInactive() {
        var secret = storedSecret();
        UUID secretId = secret.requireId();
        Instant later = Instant.now().plus(Duration.ofHours(1));
        var open = storedLink(secretId, 1, 0, later);
        var usedUp = storedLink(secretId, 1, 1, later);
        var expired = storedLink(secretId, 1, 0, Instant.now().minus(Duration.ofMinutes(1)));
        when(secretRepository.findByIdAndVaultId(secretId, VAULT_ID)).thenReturn(Optional.of(secret));
        when(shareLinkRepository.findAllBySecretIdOrderByCreatedAtDesc(secretId))
                .thenReturn(List.of(open, usedUp, expired));

        var links = service.list(MANAGER, VAULT_ID, secretId);

        assertThat(links).extracting(ShareLinkResponse::active).containsExactly(true, false, false);
    }

    @Test
    @DisplayName("revoking deletes the link; an unknown link is not found")
    void revoke_deletesLinkOrIsNotFound() {
        var secret = storedSecret();
        UUID secretId = secret.requireId();
        var link = storedLink(secretId, 1, 0, Instant.now().plus(Duration.ofHours(1)));
        UUID unknownId = UUID.randomUUID();
        when(secretRepository.findByIdAndVaultId(secretId, VAULT_ID)).thenReturn(Optional.of(secret));
        when(shareLinkRepository.findByIdAndSecretId(link.requireId(), secretId)).thenReturn(Optional.of(link));
        when(shareLinkRepository.findByIdAndSecretId(unknownId, secretId)).thenReturn(Optional.empty());

        service.revoke(MANAGER, VAULT_ID, secretId, link.requireId());

        verify(shareLinkRepository).delete(link);
        assertThatThrownBy(() -> service.revoke(MANAGER, VAULT_ID, secretId, unknownId))
                .extracting(ShareLinkServiceTest::codeOf)
                .isEqualTo(ErrorCode.SHARE_LINK_NOT_FOUND);
    }

    @Test
    @DisplayName("tokens and values never show up when the responses are printed, e.g. in a log")
    void responses_neverPrintTokenOrValue() {
        var secret = storedSecret();
        when(secretRepository.findByIdAndVaultId(secret.requireId(), VAULT_ID)).thenReturn(Optional.of(secret));
        savesAsIs();
        var created = service.create(MANAGER, VAULT_ID, secret.requireId(), new CreateShareLinkRequest(60, 1));

        var shared = new SharedSecretResponse(
                "Mail", SecretType.LOGIN, "pa55word", SecretFields.EMPTY, Instant.now(), 0);

        assertThat(created.toString()).doesNotContain(created.token());
        assertThat(new RedeemShareLinkRequest(created.token()).toString()).doesNotContain(created.token());
        assertThat(shared.toString()).doesNotContain("pa55word");
    }

    @Test
    @DisplayName("a secret moved to the trash stops being shared: all its links are deleted")
    void onSecretTrashed_deletesItsLinks() {
        UUID secretId = UUID.randomUUID();

        service.onSecretTrashed(new SecretTrashedEvent(secretId, VAULT_ID));

        verify(shareLinkRepository).deleteAllBySecretId(secretId);
    }

    @Test
    @DisplayName("the hourly clean-up removes links that can never open again")
    void deleteUnusableLinks_removesExpiredAndUsedUpLinks() {
        when(shareLinkRepository.deleteUnusable(any(Instant.class))).thenReturn(2);

        service.deleteUnusableLinks();

        verify(shareLinkRepository).deleteUnusable(any(Instant.class));
    }
}