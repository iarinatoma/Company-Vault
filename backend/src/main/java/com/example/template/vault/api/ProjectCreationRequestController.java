package com.example.template.vault.api;

import com.example.template.shared.security.AuthPrincipal;
import com.example.template.vault.dto.CreateProjectCreationRequestRequest;
import com.example.template.vault.dto.ProjectCreationRequestResponse;
import com.example.template.vault.service.ProjectCreationRequestService;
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

/** Project creation requests: Project Owners submit requests; Administrators approve or deny them. */
@RestController
@RequestMapping("/api/v{version}/project-requests")
public class ProjectCreationRequestController {

    private final ProjectCreationRequestService service;

    public ProjectCreationRequestController(ProjectCreationRequestService service) {
        this.service = service;
    }

    @Operation(summary = "Submit a request to create a new project vault", description = "Project Owners only.")
    @PostMapping(version = "1")
    @PreAuthorize("hasRole('PROJECT_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectCreationRequestResponse submit(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody CreateProjectCreationRequestRequest request) {
        return service.submit(principal, request);
    }

    @Operation(summary = "List the caller's own project creation requests", description = "Newest first.")
    @GetMapping(path = "/mine", version = "1")
    @PreAuthorize("isAuthenticated()")
    public List<ProjectCreationRequestResponse> mine(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.mine(principal);
    }

    @Operation(summary = "Withdraw one's own pending project creation request")
    @PostMapping(path = "/{requestId}/withdraw", version = "1")
    @PreAuthorize("isAuthenticated()")
    public ProjectCreationRequestResponse withdraw(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return service.withdraw(principal, requestId);
    }

    @Operation(summary = "List all pending project creation requests", description = "Administrators only.")
    @GetMapping(path = "/pending", version = "1")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public List<ProjectCreationRequestResponse> pending(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.pendingForAdmin(principal);
    }

    @Operation(
            summary = "Approve a project creation request",
            description = "Creates the project vault and grants MANAGE to the requesting Project Owner.")
    @PostMapping(path = "/{requestId}/approve", version = "1")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public ProjectCreationRequestResponse approve(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return service.approve(principal, requestId);
    }

    @Operation(summary = "Deny a project creation request", description = "Administrators only.")
    @PostMapping(path = "/{requestId}/deny", version = "1")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public ProjectCreationRequestResponse deny(
            @AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID requestId) {
        return service.deny(principal, requestId);
    }
}