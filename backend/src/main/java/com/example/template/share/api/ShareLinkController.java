package com.example.template.share.api;

import com.example.template.share.dto.CreateShareLinkRequest;
import com.example.template.share.dto.RedeemShareLinkRequest;
import com.example.template.share.dto.ShareLinkCreatedResponse;
import com.example.template.share.dto.ShareLinkResponse;
import com.example.template.share.dto.SharedSecretResponse;
import com.example.template.share.service.ShareLinkService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** One-time share links for secrets (spec 4.4). */
@RestController
@RequestMapping("/api/v{version}")
public class ShareLinkController {

    private final ShareLinkService shareLinkService;

    public ShareLinkController(ShareLinkService shareLinkService) {
        this.shareLinkService = shareLinkService;
    }

    @Operation(
            summary = "Create a one-time share link for a secret",
            description = "Needs MANAGE on the vault. 5 minutes to 7 days, 1 to 10 views. The token is in this "
                    + "response only — it is not stored and cannot be shown again.")
    @PostMapping(path = "/vaults/{vaultId}/secrets/{secretId}/share-links", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.CREATED)
    public ShareLinkCreatedResponse create(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID secretId,
            @Valid @RequestBody CreateShareLinkRequest request) {
        return shareLinkService.create(principal, vaultId, secretId, request);
    }

    @Operation(summary = "List the share links of a secret", description = "Needs MANAGE on the vault. Never tokens.")
    @GetMapping(path = "/vaults/{vaultId}/secrets/{secretId}/share-links", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<ShareLinkResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID secretId) {
        return shareLinkService.list(principal, vaultId, secretId);
    }

    @Operation(summary = "Revoke a share link", description = "Needs MANAGE on the vault. The link never opens again.")
    @DeleteMapping(path = "/vaults/{vaultId}/secrets/{secretId}/share-links/{linkId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID secretId,
            @PathVariable UUID linkId) {
        shareLinkService.revoke(principal, vaultId, secretId, linkId);
    }

    @Operation(
            summary = "Open a share link",
            description = "Public — no account needed. Uses up one view. The token goes in the body, never in "
                    + "the URL. Unknown, expired, used-up and revoked links all answer 404 SHARE_LINK_INVALID.")
    @PostMapping(path = "/share-links/redeem", version = "1")
    @PreAuthorize("permitAll()")
    public SharedSecretResponse redeem(@Valid @RequestBody RedeemShareLinkRequest request) {
        return shareLinkService.redeem(request);
    }
}