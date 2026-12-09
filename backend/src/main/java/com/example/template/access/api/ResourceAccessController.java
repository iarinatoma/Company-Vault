package com.example.template.access.api;

import com.example.template.access.dto.GrantResourceAccessRequest;
import com.example.template.access.dto.ResourceAccessOverviewResponse;
import com.example.template.access.service.ResourceAccessService;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceType;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unified "Who has access?" view and immediate access revocation across vaults, folders, and secrets.
 */
@RestController
@RequestMapping("/api/v{version}/access/{resourceType}/{resourceId}")
public class ResourceAccessController {

    private final ResourceAccessService resourceAccessService;

    public ResourceAccessController(ResourceAccessService resourceAccessService) {
        this.resourceAccessService = resourceAccessService;
    }

    @Operation(
            summary = "Who has access to this resource?",
            description = "Lists all users and groups with effective access (direct, inherited, or via group) "
                    + "plus explicit NO_ACCESS overrides. Requires MANAGE on the resource or ADMINISTRATOR.")
    @GetMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public ResourceAccessOverviewResponse getOverview(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable ResourceType resourceType,
            @PathVariable UUID resourceId) {
        return resourceAccessService.getOverview(principal, resourceType, resourceId);
    }

    @Operation(
            summary = "Grant or update a user's direct level on a folder or secret",
            description = "Use NO_ACCESS to block inherited access on a specific folder or secret.")
    @PutMapping(path = "/users/{userId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setUserAccess(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable ResourceType resourceType,
            @PathVariable UUID resourceId,
            @PathVariable UUID userId,
            @Valid @RequestBody GrantResourceAccessRequest request) {
        resourceAccessService.setUserAccess(
                principal, resourceType, resourceId, userId, request.accessLevel(), request.expiresAt());
    }

    @Operation(
            summary = "Immediately revoke a user's access",
            description = "Removes a direct grant immediately. If access is inherited on a folder/secret and "
                    + "blockInherited=true, sets an explicit NO_ACCESS override.")
    @DeleteMapping(path = "/users/{userId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeUserAccess(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable ResourceType resourceType,
            @PathVariable UUID resourceId,
            @PathVariable UUID userId,
            @RequestParam(defaultValue = "false") boolean blockInherited) {
        resourceAccessService.revokeUserAccess(principal, resourceType, resourceId, userId, blockInherited);
    }

    @Operation(
            summary = "Grant or update a group's direct level on a folder or secret",
            description = "Use NO_ACCESS to block inherited group access on a specific folder or secret.")
    @PutMapping(path = "/groups/{groupId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setGroupAccess(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable ResourceType resourceType,
            @PathVariable UUID resourceId,
            @PathVariable UUID groupId,
            @Valid @RequestBody GrantResourceAccessRequest request) {
        resourceAccessService.setGroupAccess(
                principal, resourceType, resourceId, groupId, request.accessLevel(), request.expiresAt());
    }

    @Operation(
            summary = "Immediately revoke a group's access",
            description = "Removes a direct group grant immediately. If access is inherited on a folder/secret and "
                    + "blockInherited=true, sets an explicit NO_ACCESS override.")
    @DeleteMapping(path = "/groups/{groupId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeGroupAccess(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable ResourceType resourceType,
            @PathVariable UUID resourceId,
            @PathVariable UUID groupId,
            @RequestParam(defaultValue = "false") boolean blockInherited) {
        resourceAccessService.revokeGroupAccess(principal, resourceType, resourceId, groupId, blockInherited);
    }
}