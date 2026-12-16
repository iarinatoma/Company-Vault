package com.example.template.secret.api;

import com.example.template.secret.dto.TrashedSecretResponse;
import com.example.template.secret.service.SecretTrashService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The trash of a vault: deleted secrets, until they are restored or deleted for good. */
@RestController
@RequestMapping("/api/v{version}/vaults/{vaultId}/trash")
public class SecretTrashController {

    private final SecretTrashService secretTrashService;

    public SecretTrashController(SecretTrashService secretTrashService) {
        this.secretTrashService = secretTrashService;
    }

    @Operation(
            summary = "List the trash of a vault",
            description = "Needs MANAGE on the vault. Metadata only, never values. Each entry says when it will be "
                    + "deleted for good (purgeAt).")
    @GetMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<TrashedSecretResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId) {
        return secretTrashService.list(principal, vaultId);
    }

    @Operation(
            summary = "Restore a secret from the trash",
            description = "Needs MANAGE on the vault, which must not be archived. The secret goes back to its folder "
                    + "(or the vault root if the folder is gone) with the access of its folder and vault.")
    @PostMapping(path = "/{secretId}/restore", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID secretId) {
        secretTrashService.restore(principal, vaultId, secretId);
    }

    @Operation(
            summary = "Delete a secret from the trash for good",
            description = "Needs MANAGE on the vault, which must not be archived. Cannot be undone.")
    @DeleteMapping(path = "/{secretId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteForGood(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID secretId) {
        secretTrashService.deleteForGood(principal, vaultId, secretId);
    }
}