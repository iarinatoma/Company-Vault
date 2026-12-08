package com.example.template.folder.api;

import com.example.template.folder.service.FolderMemberService;
import com.example.template.group.dto.GroupOption;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.vault.dto.AddVaultMemberRequest;
import com.example.template.vault.dto.UpdateVaultMemberRequest;
import com.example.template.vault.dto.VaultGroupMemberResponse;
import com.example.template.vault.dto.VaultMemberResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Access on one folder: grants for users and groups that override what is inherited from the vault.
 * Who may call it (MANAGE on the folder, own or inherited, or an administrator) is checked in the service.
 */
@RestController
@RequestMapping("/api/v{version}/vaults/{vaultId}/folders/{folderId}/members")
public class FolderMemberController {

    private final FolderMemberService folderMemberService;

    public FolderMemberController(FolderMemberService folderMemberService) {
        this.folderMemberService = folderMemberService;
    }

    @Operation(
            summary = "List the users with their own grant on a folder",
            description = "Grants here override what the users inherit from the vault. Needs MANAGE on the folder.")
    @GetMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<VaultMemberResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID folderId) {
        return folderMemberService.list(principal, vaultId, folderId);
    }

    @Operation(
            summary = "Give a user (by e-mail) a level on a folder",
            description = "Overrides the inherited level, higher or lower. NO_ACCESS hides the folder from the user.")
    @PostMapping(version = "1")
    @PreAuthorize("isAuthenticated()")
    public VaultMemberResponse add(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID folderId,
            @Valid @RequestBody AddVaultMemberRequest request) {
        return folderMemberService.add(principal, vaultId, folderId, request);
    }

    @Operation(summary = "Change a user's level on a folder", description = "NO_ACCESS hides the folder from the user.")
    @PutMapping(path = "/{userId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    public VaultMemberResponse update(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID folderId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateVaultMemberRequest request) {
        return folderMemberService.update(principal, vaultId, folderId, userId, request);
    }

    @Operation(
            summary = "Remove a user's grant on a folder",
            description = "The user falls back to what they inherit from the vault. Takes effect immediately.")
    @DeleteMapping(path = "/{userId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID folderId,
            @PathVariable UUID userId) {
        folderMemberService.remove(principal, vaultId, folderId, userId);
    }

    @Operation(summary = "List the groups with a grant on a folder", description = "Needs MANAGE on the folder.")
    @GetMapping(path = "/groups", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<VaultGroupMemberResponse> listGroups(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID folderId) {
        return folderMemberService.listGroups(principal, vaultId, folderId);
    }

    @Operation(summary = "List the groups that can be given access to a folder", description = "Needs MANAGE on the folder.")
    @GetMapping(path = "/group-options", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<GroupOption> groupOptions(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID vaultId, @PathVariable UUID folderId) {
        return folderMemberService.groupOptions(principal, vaultId, folderId);
    }

    @Operation(
            summary = "Give a group a level on a folder, or change it",
            description = "Overrides what the group's members inherit, higher or lower; NO_ACCESS hides the folder.")
    @PutMapping(path = "/groups/{groupId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    public VaultGroupMemberResponse setGroupLevel(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID folderId,
            @PathVariable UUID groupId,
            @Valid @RequestBody UpdateVaultMemberRequest request) {
        return folderMemberService.setGroupLevel(
                principal, vaultId, folderId, groupId, request.accessLevel(), request.expiresAt());
    }

    @Operation(
            summary = "Remove a group's grant on a folder",
            description = "Its members fall back to what they inherit from the vault. Takes effect immediately.")
    @DeleteMapping(path = "/groups/{groupId}", version = "1")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeGroup(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID vaultId,
            @PathVariable UUID folderId,
            @PathVariable UUID groupId) {
        folderMemberService.removeGroup(principal, vaultId, folderId, groupId);
    }
}