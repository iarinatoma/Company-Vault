package com.example.template.secret.api;

import com.example.template.secret.dto.SecretAccessResponse;
import com.example.template.secret.service.SecretAccessService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "Who has access to this secret?" (spec 4.4). The access check is in the service. */
@RestController
@RequestMapping("/api/v{version}/vaults/{vaultId}/secrets/{secretId}/access")
public class SecretAccessController {

    private final SecretAccessService secretAccessService;

    public SecretAccessController(SecretAccessService secretAccessService) {
        this.secretAccessService = secretAccessService;
    }

    @Operation(
            summary = "List who has access to a secret",
            description = "Everyone who can see the secret, with their effective level and where it comes from "
                    + "(secret, folder or vault; own grant or a group). Needs MANAGE on the secret; an "
                    + "administrator may look at any secret outside personal vaults.")
    @GetMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<SecretAccessResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID secretId) {
        return secretAccessService.list(principal, vaultId, secretId);
    }
}