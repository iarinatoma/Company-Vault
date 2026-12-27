package com.example.template.vault.api;

import com.example.template.shared.security.AuthPrincipal;
import com.example.template.vault.dto.PersonalVaultCountResponse;
import com.example.template.vault.dto.VaultOverviewResponse;
import com.example.template.vault.service.VaultOverviewService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The administrators' overview of all vaults and projects — metadata only (spec 4.7). */
@RestController
@RequestMapping("/api/v{version}/admin/vaults")
public class VaultOverviewController {

    private final VaultOverviewService vaultOverviewService;

    public VaultOverviewController(VaultOverviewService vaultOverviewService) {
        this.vaultOverviewService = vaultOverviewService;
    }

    @Operation(
            summary = "Overview of all vaults and projects",
            description = "Administrators only. Every general and project vault, archived ones included, with its "
                    + "owners and the number of members, groups and live secrets. Personal vaults are not listed. "
                    + "Metadata only, never secret values.")
    @GetMapping(version = "1")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public List<VaultOverviewResponse> overview(@AuthenticationPrincipal AuthPrincipal principal) {
        return vaultOverviewService.overview(principal);
    }

    @Operation(
            summary = "Number of personal vaults",
            description = "Administrators only. Personal vaults are private: only how many there are.")
    @GetMapping(path = "/personal-count", version = "1")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public PersonalVaultCountResponse personalVaultCount(@AuthenticationPrincipal AuthPrincipal principal) {
        return vaultOverviewService.personalVaultCount(principal);
    }
}