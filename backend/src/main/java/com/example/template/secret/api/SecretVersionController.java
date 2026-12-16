package com.example.template.secret.api;

import com.example.template.secret.dto.SecretValueResponse;
import com.example.template.secret.dto.SecretVersionResponse;
import com.example.template.secret.service.SecretVersionService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The version history of a secret: earlier contents, saved before every edit that changed it. */
@RestController
@RequestMapping("/api/v{version}/vaults/{vaultId}/secrets/{secretId}/versions")
public class SecretVersionController {

    private final SecretVersionService secretVersionService;

    public SecretVersionController(SecretVersionService secretVersionService) {
        this.secretVersionService = secretVersionService;
    }

    @Operation(
            summary = "List the earlier versions of a secret",
            description = "Needs READ on the secret. Newest first, metadata only, never values.")
    @GetMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<SecretVersionResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID secretId) {
        return secretVersionService.list(principal, vaultId, secretId);
    }

    @Operation(
            summary = "Reveal the value of an earlier version",
            description = "Needs READ on the secret. Decrypts the value and fields of that version.")
    @GetMapping(path = "/{versionId}/value", version = "1")
    @PreAuthorize("isAuthenticated()")
    public SecretValueResponse reveal(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID secretId,
            @PathVariable UUID versionId) {
        return secretVersionService.reveal(principal, vaultId, secretId, versionId);
    }

    @Operation(
            summary = "Restore an earlier version",
            description = "Needs WRITE on the secret; the vault must not be archived. Copies the version back into "
                    + "the secret and keeps the current content as the newest version. Folder and access stay.")
    @PostMapping(path = "/{versionId}/restore", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID secretId,
            @PathVariable UUID versionId) {
        secretVersionService.restore(principal, vaultId, secretId, versionId);
    }
}