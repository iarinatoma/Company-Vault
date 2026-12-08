package com.example.template.vault.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.dto.CreateProjectCreationRequestRequest;
import com.example.template.vault.dto.ProjectCreationRequestResponse;
import com.example.template.vault.model.ProjectCreationRequest;
import com.example.template.vault.model.ProjectCreationRequestStatus;
import com.example.template.vault.repository.ProjectCreationRequestRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Project creation requests: a Project Owner requests a new project vault, and an Administrator
 * approves (creating the project vault with the requester as MANAGE owner) or denies it.
 */
@Service
public class ProjectCreationRequestService {

    private static final Logger log = LoggerFactory.getLogger(ProjectCreationRequestService.class);

    private final ProjectCreationRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final VaultService vaultService;
    private final @Nullable AuditEventPublisher auditEvents;

    public ProjectCreationRequestService(
            ProjectCreationRequestRepository requestRepository,
            UserRepository userRepository,
            VaultService vaultService,
            @Nullable AuditEventPublisher auditEvents) {
        this.requestRepository = requestRepository;
        this.userRepository = userRepository;
        this.vaultService = vaultService;
        this.auditEvents = auditEvents;
    }

    @Transactional
    public ProjectCreationRequestResponse submit(
            AuthPrincipal principal, CreateProjectCreationRequestRequest request) {
        if (principal.role() != Role.PROJECT_OWNER) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only project owners can request project creation");
        }
        String cleanName = request.name().strip();
        if (requestRepository.existsByRequesterIdAndNameIgnoreCaseAndStatus(
                principal.userId(), cleanName, ProjectCreationRequestStatus.PENDING)) {
            throw new ApiException(ErrorCode.PROJECT_REQUEST_ALREADY_PENDING);
        }

        var saved = new ProjectCreationRequest();
        saved.setRequesterId(principal.userId());
        saved.setName(cleanName);
        saved.setDescription(blankToNull(request.description()));
        saved.setReason(blankToNull(request.reason()));
        saved.setStatus(ProjectCreationRequestStatus.PENDING);
        requestRepository.save(saved);

        log.info("Project creation request {} ('{}') submitted by {}", saved.requireId(), cleanName, principal.userId());
        publish(principal, AuditAction.PROJECT_REQUEST_CREATED, ResourceType.PROJECT, saved.requireId(), null,
                "project creation requested: " + cleanName);
        return toResponses(List.of(saved)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<ProjectCreationRequestResponse> mine(AuthPrincipal principal) {
        return toResponses(requestRepository.findAllByRequesterIdOrderByCreatedAtDesc(principal.userId()));
    }

    @Transactional(readOnly = true)
    public List<ProjectCreationRequestResponse> pendingForAdmin(AuthPrincipal principal) {
        if (principal.role() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        return toResponses(requestRepository.findAllByStatusOrderByCreatedAtAsc(ProjectCreationRequestStatus.PENDING));
    }

    @Transactional
    public ProjectCreationRequestResponse withdraw(AuthPrincipal principal, UUID requestId) {
        var request = requestRepository
                .findById(requestId)
                .filter(found -> found.getRequesterId().equals(principal.userId()))
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_REQUEST_NOT_FOUND));
        requirePending(request);
        request.setStatus(ProjectCreationRequestStatus.WITHDRAWN);
        request.setDecidedAt(Instant.now());
        log.info("User {} withdrew project creation request {}", principal.userId(), requestId);
        publish(principal, AuditAction.PROJECT_REQUEST_WITHDRAWN, ResourceType.PROJECT, requestId, null,
                "project creation request withdrawn");
        return toResponses(List.of(request)).getFirst();
    }

    @Transactional
    public ProjectCreationRequestResponse approve(AuthPrincipal admin, UUID requestId) {
        if (admin.role() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        var request = requestRepository
                .findById(requestId)
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_REQUEST_NOT_FOUND));
        requirePending(request);

        var createdVault = vaultService.createProjectForOwner(
                admin, request.getRequesterId(), request.getName(), request.getDescription());

        request.setStatus(ProjectCreationRequestStatus.APPROVED);
        request.setDecidedBy(admin.userId());
        request.setDecidedAt(Instant.now());
        request.setCreatedVaultId(createdVault.id());

        log.info("Project creation request {} approved by {} -> vault {}", requestId, admin.userId(), createdVault.id());
        publish(admin, AuditAction.PROJECT_REQUEST_APPROVED, ResourceType.VAULT, createdVault.id(), createdVault.id(),
                "project creation request approved: " + request.getName());
        return toResponses(List.of(request)).getFirst();
    }

    @Transactional
    public ProjectCreationRequestResponse deny(AuthPrincipal admin, UUID requestId) {
        if (admin.role() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        var request = requestRepository
                .findById(requestId)
                .orElseThrow(() -> new ApiException(ErrorCode.PROJECT_REQUEST_NOT_FOUND));
        requirePending(request);

        request.setStatus(ProjectCreationRequestStatus.DENIED);
        request.setDecidedBy(admin.userId());
        request.setDecidedAt(Instant.now());

        log.info("Project creation request {} denied by {}", requestId, admin.userId());
        publish(admin, AuditAction.PROJECT_REQUEST_DENIED, ResourceType.PROJECT, requestId, null,
                "project creation request denied: " + request.getName());
        return toResponses(List.of(request)).getFirst();
    }

    private void publish(
            AuthPrincipal actor,
            AuditAction action,
            ResourceType targetType,
            UUID targetId,
            @Nullable UUID projectId,
            String details) {
        if (auditEvents != null) {
            auditEvents.publish(actor.userId(), actor.email(), action, targetType, targetId, projectId, details);
        }
    }

    private static void requirePending(ProjectCreationRequest request) {
        if (request.getStatus() != ProjectCreationRequestStatus.PENDING) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "This request has already been decided");
        }
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private List<ProjectCreationRequestResponse> toResponses(List<ProjectCreationRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> emails = userRepository
                .findAllById(requests.stream().map(ProjectCreationRequest::getRequesterId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
        return requests.stream()
                .map(r -> new ProjectCreationRequestResponse(
                        r.requireId(),
                        r.getRequesterId(),
                        emails.getOrDefault(r.getRequesterId(), ""),
                        r.getName(),
                        r.getDescription(),
                        r.getReason(),
                        r.getStatus(),
                        Objects.requireNonNull(r.getCreatedAt()),
                        r.getDecidedAt(),
                        r.getCreatedVaultId()))
                .toList();
    }
}