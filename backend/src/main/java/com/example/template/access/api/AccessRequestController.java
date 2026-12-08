package com.example.template.access.api;

import com.example.template.access.dto.AccessRequestResponse;
import com.example.template.access.dto.CreateAccessRequestRequest;
import com.example.template.access.service.AccessRequestService;
import com.example.template.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Access requests (spec 4.4): ask for access, see one's own requests, and — as a manager — decide. */
@RestController
@RequestMapping("/api/v{version}/access-requests")
public class AccessRequestController {

    private final AccessRequestService accessRequestService;

    public AccessRequestController(AccessRequestService accessRequestService) {
        this.accessRequestService = accessRequestService;
    }

    @Operation(summary = "List one's own access requests", description = "Newest first, in every state.")
    @GetMapping(path = "/mine", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<AccessRequestResponse> mine(@AuthenticationPrincipal AuthPrincipal principal) {
        return accessRequestService.mine(principal);
    }

    @Operation(
            summary = "Ask for more access on a vault one is in, or for a folder in it",
            description = "Only inside a vault the caller can enter. Not for personal or archived vaults, not for "
                    + "auditors; one open request per resource. More for a while falls back afterwards.")
    @PostMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.CREATED)
    public AccessRequestResponse create(
            @AuthenticationPrincipal AuthPrincipal principal, @Valid @RequestBody CreateAccessRequestRequest request) {
        return accessRequestService.create(principal, request);
    }

    @Operation(summary = "Take back one's own open request")
    @PostMapping(path = "/{requestId}/withdraw", version = "1")
    @PreAuthorize("isAuthenticated()")
    public AccessRequestResponse withdraw(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return accessRequestService.withdraw(principal, requestId);
    }

    @Operation(
            summary = "List the open requests about a vault",
            description = "Only those the caller may decide: MANAGE on the vault or the folder, or an administrator.")
    @GetMapping(path = "/vaults/{vaultId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<AccessRequestResponse> pendingForVault(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId) {
        return accessRequestService.pendingForVault(principal, vaultId);
    }

    @Operation(
            summary = "Approve a request",
            description = "Gives the requester the level they asked for, until the date they asked for (if any).")
    @PostMapping(path = "/{requestId}/approve", version = "1")
    @PreAuthorize("isAuthenticated()")
    public AccessRequestResponse approve(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return accessRequestService.approve(principal, requestId);
    }

    @Operation(summary = "Deny a request")
    @PostMapping(path = "/{requestId}/deny", version = "1")
    @PreAuthorize("isAuthenticated()")
    public AccessRequestResponse deny(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return accessRequestService.deny(principal, requestId);
    }
}
