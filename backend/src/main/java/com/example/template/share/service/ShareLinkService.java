package com.example.template.share.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.service.AccessControl;
import com.example.template.keys.service.EnvelopeEncryption;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.model.Secret;
import com.example.template.secret.repository.SecretRepository;
import com.example.template.secret.service.SecretFieldsJson;
import com.example.template.share.dto.CreateShareLinkRequest;
import com.example.template.share.dto.RedeemShareLinkRequest;
import com.example.template.share.dto.ShareLinkCreatedResponse;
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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-time share links (spec 4.4): someone with MANAGE on the vault creates a link for a secret
 * with a time limit and a view limit; anyone holding the link can open it — without an account —
 * until it expires or all views are used. Tokens are 256-bit random values stored only as
 * SHA-256 hashes; the value is decrypted only when the link is actually opened.
 */
@Service
public class ShareLinkService {

    private static final Logger log = LoggerFactory.getLogger(ShareLinkService.class);
    private static final int TOKEN_BYTES = 32;

    private final ShareLinkRepository shareLinkRepository;
    private final SecretRepository secretRepository;
    private final AccessControl accessControl;
    private final EnvelopeEncryption envelopeEncryption;
    private final SecureRandom secureRandom = new SecureRandom();
    private final @Nullable AuditEventPublisher auditEvents;

    public ShareLinkService(
            ShareLinkRepository shareLinkRepository,
            SecretRepository secretRepository,
            AccessControl accessControl,
            EnvelopeEncryption envelopeEncryption,
            @Nullable AuditEventPublisher auditEvents) {
        this.shareLinkRepository = shareLinkRepository;
        this.secretRepository = secretRepository;
        this.accessControl = accessControl;
        this.envelopeEncryption = envelopeEncryption;
        this.auditEvents = auditEvents;
    }

    /** Creates a link; sharing needs MANAGE on the vault (spec 3: "Manage (share/delete)"). */
    @Transactional
    public ShareLinkCreatedResponse create(
            AuthPrincipal principal, UUID vaultId, UUID secretId, CreateShareLinkRequest request) {
        requireManage(principal, vaultId);
        findSecret(vaultId, secretId);

        String token = newToken();
        var link = new ShareLink();
        link.setSecretId(secretId);
        link.setTokenHash(sha256Hex(token));
        link.setExpiresAt(Instant.now().plus(Duration.ofMinutes(request.expiresInMinutes())));
        link.setMaxViews(request.maxViews());
        link.setViewCount(0);
        link.setCreatedBy(principal.userId());
        link = shareLinkRepository.save(link);

        log.info(
                "Share link {} created for secret {} in vault {} by {} (max {} views)",
                link.requireId(),
                secretId,
                vaultId,
                principal.userId(),
                link.getMaxViews());
        publish(principal.userId(), AuditAction.SHARED, secretId, "share link created");
        return new ShareLinkCreatedResponse(link.requireId(), token, link.getExpiresAt(), link.getMaxViews());
    }

    /** The links of a secret, newest first, with whether each one still opens. */
    @Transactional(readOnly = true)
    public List<ShareLinkResponse> list(AuthPrincipal principal, UUID vaultId, UUID secretId) {
        requireManage(principal, vaultId);
        findSecret(vaultId, secretId);
        Instant now = Instant.now();
        return shareLinkRepository.findAllBySecretIdOrderByCreatedAtDesc(secretId).stream()
                .map(link -> toResponse(link, now))
                .toList();
    }

    /** Revokes a link at once: it never opens again. */
    @Transactional
    public void revoke(AuthPrincipal principal, UUID vaultId, UUID secretId, UUID linkId) {
        requireManage(principal, vaultId);
        findSecret(vaultId, secretId);
        var link = shareLinkRepository
                .findByIdAndSecretId(linkId, secretId)
                .orElseThrow(() -> new ApiException(ErrorCode.SHARE_LINK_NOT_FOUND));
        shareLinkRepository.delete(link);
        log.info("Share link {} for secret {} revoked by {}", linkId, secretId, principal.userId());
        publish(principal.userId(), AuditAction.SHARE_LINK_REVOKED, secretId, "share link revoked");
    }

    /**
     * Opens a link (public, no account): uses up one view and returns the decrypted secret. An
     * unknown, expired, used-up or revoked link all give the same answer, so the response never
     * tells which tokens exist.
     */
    @Transactional
    public SharedSecretResponse redeem(RedeemShareLinkRequest request) {
        String tokenHash = sha256Hex(request.token());
        if (shareLinkRepository.consumeView(tokenHash, Instant.now()) == 0) {
            throw new ApiException(ErrorCode.SHARE_LINK_INVALID);
        }
        var link = shareLinkRepository
                .findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(ErrorCode.SHARE_LINK_INVALID));
        var secret = secretRepository
                .findById(link.getSecretId())
                .orElseThrow(() -> new ApiException(ErrorCode.SHARE_LINK_INVALID));

        var vault = new ResourceRef(ResourceType.VAULT, secret.getVaultId());
        String value = envelopeEncryption.decrypt(vault, secret.getEncryptedValue());
        String encryptedFields = secret.getEncryptedFields();
        SecretFields fields = encryptedFields == null
                ? SecretFields.EMPTY
                : SecretFieldsJson.read(envelopeEncryption.decrypt(vault, encryptedFields));

        log.info(
                "Share link {} for secret {} opened ({} of {} views used)",
                link.requireId(),
                secret.requireId(),
                link.getViewCount(),
                link.getMaxViews());
        publish(null, AuditAction.SHARE_LINK_REDEEMED, secret.requireId(), "share link opened");
        return new SharedSecretResponse(
                secret.getName(),
                secret.getType(),
                value,
                fields,
                link.getExpiresAt(),
                Math.max(0, link.getMaxViews() - link.getViewCount()));
    }

    /** Every hour: deletes links that can never open again. */
    @Scheduled(cron = "0 15 * * * *")
    @Transactional
    public void deleteUnusableLinks() {
        int removed = shareLinkRepository.deleteUnusable(Instant.now());
        if (removed > 0) {
            log.info("Removed {} expired or used-up share links", removed);
        }
    }

    private void requireManage(AuthPrincipal principal, UUID vaultId) {
        accessControl.require(principal, new ResourceRef(ResourceType.VAULT, vaultId), AccessLevel.MANAGE);
    }

    private void publish(@Nullable UUID actorId, AuditAction action, UUID targetId, String details) {
        if (auditEvents != null) {
            auditEvents.publish(actorId, action, ResourceType.SECRET, targetId, details);
        }
    }

    private Secret findSecret(UUID vaultId, UUID secretId) {
        return secretRepository
                .findByIdAndVaultId(secretId, vaultId)
                .orElseThrow(() -> new ApiException(ErrorCode.SECRET_NOT_FOUND));
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static ShareLinkResponse toResponse(ShareLink link, Instant now) {
        return new ShareLinkResponse(
                link.requireId(),
                Objects.requireNonNull(link.getCreatedAt()),
                link.getExpiresAt(),
                link.getMaxViews(),
                link.getViewCount(),
                link.isActiveAt(now));
    }
}