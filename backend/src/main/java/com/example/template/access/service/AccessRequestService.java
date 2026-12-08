package com.example.template.access.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.access.dto.AccessRequestResponse;
import com.example.template.access.dto.CreateAccessRequestRequest;
import com.example.template.access.model.AccessRequest;
import com.example.template.access.model.AccessRequestStatus;
import com.example.template.access.repository.AccessRequestRepository;
import com.example.template.folder.repository.FolderRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceRef;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import com.example.template.user.model.User;
import com.example.template.user.repository.UserRepository;
import com.example.template.vault.model.Vault;
import com.example.template.vault.model.VaultType;
import com.example.template.vault.repository.VaultRepository;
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
 * Access requests (spec 4.4, optional): a user asks for a level on a vault or a folder, and whoever
 * manages it — MANAGE on that vault or folder, or an administrator — approves or denies. Approving
 * creates the grant through {@link AccessControl}, with the requested time limit if there is one.
 *
 * <p>Rules: one can only ask inside a vault one can already enter — for more on the vault itself or
 * for a folder in it; nobody sees or asks for vaults they are not in (least privilege). No requests
 * in personal vaults (private) or archived vaults (read-only); auditors never ask (they never get
 * access); at most one open request per person and resource. Asking for more for a while (e.g.
 * WRITE for 7 days on top of READ) is a temporary upgrade: afterwards one has what one had before.
 */
@Service
public class AccessRequestService {

    private static final Logger log = LoggerFactory.getLogger(AccessRequestService.class);

    private final AccessRequestRepository requestRepository;
    private final AccessControl accessControl;
    private final VaultRepository vaultRepository;
    private final FolderRepository folderRepository;
    private final UserRepository userRepository;
    private final @Nullable AuditEventPublisher auditEvents;

    public AccessRequestService(
            AccessRequestRepository requestRepository,
            AccessControl accessControl,
            VaultRepository vaultRepository,
            FolderRepository folderRepository,
            UserRepository userRepository,
            @Nullable AuditEventPublisher auditEvents) {
        this.requestRepository = requestRepository;
        this.accessControl = accessControl;
        this.vaultRepository = vaultRepository;
        this.folderRepository = folderRepository;
        this.userRepository = userRepository;
        this.auditEvents = auditEvents;
    }

    /** Asks for a level on a vault one is already in, or on a folder of it. */
    @Transactional
    public AccessRequestResponse create(AuthPrincipal principal, CreateAccessRequestRequest request) {
        if (principal.role() == Role.AUDITOR) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Auditors never get access to secrets");
        }
        if (request.accessLevel() == AccessLevel.NO_ACCESS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Ask for READ, WRITE or MANAGE");
        }
        var resource = new ResourceRef(request.resourceType(), request.resourceId());
        UUID vaultId = vaultOf(resource);
        var vault = vaultRepository.findById(vaultId).orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        // Only inside a vault one is already in: others do not even learn which vaults exist.
        accessControl.requireEntry(principal, vaultId);
        if (vault.getType() == VaultType.PERSONAL) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "A personal vault cannot be shared");
        }
        if (vault.isArchived()) {
            throw new ApiException(ErrorCode.VAULT_ARCHIVED);
        }
        if (accessControl.levelOf(principal, resource).includes(request.accessLevel())) {
            throw new ApiException(ErrorCode.ACCESS_ALREADY_GRANTED);
        }
        if (requestRepository.existsByRequesterIdAndResourceTypeAndResourceIdAndStatus(
                principal.userId(), resource.type(), resource.id(), AccessRequestStatus.PENDING)) {
            throw new ApiException(ErrorCode.ACCESS_REQUEST_ALREADY_PENDING);
        }

        var saved = new AccessRequest();
        saved.setRequesterId(principal.userId());
        saved.setVaultId(vaultId);
        saved.setResourceType(resource.type());
        saved.setResourceId(resource.id());
        saved.setAccessLevel(request.accessLevel());
        saved.setReason(blankToNull(request.reason()));
        saved.setRequestedUntil(request.until());
        saved.setStatus(AccessRequestStatus.PENDING);
        requestRepository.save(saved);
        log.info("User {} asked for {} on {} {}", principal.userId(), request.accessLevel(), resource.type(), resource.id());
        publish(principal.userId(), AuditAction.PERMISSION_CHANGED, resource.type(), resource.id(),
                "access request created");
        return toResponses(List.of(saved)).getFirst();
    }

    /** The caller's own requests, newest first. */
    @Transactional(readOnly = true)
    public List<AccessRequestResponse> mine(AuthPrincipal principal) {
        return toResponses(requestRepository.findAllByRequesterIdOrderByCreatedAtDesc(principal.userId()));
    }

    /** Takes back an open request of one's own. */
    @Transactional
    public AccessRequestResponse withdraw(AuthPrincipal principal, UUID requestId) {
        var request = requestRepository
                .findById(requestId)
                .filter(found -> found.getRequesterId().equals(principal.userId()))
                .orElseThrow(() -> new ApiException(ErrorCode.ACCESS_REQUEST_NOT_FOUND));
        requirePending(request);
        request.setStatus(AccessRequestStatus.WITHDRAWN);
        request.setDecidedAt(Instant.now());
        log.info("User {} withdrew access request {}", principal.userId(), requestId);
        publish(principal.userId(), AuditAction.ACCESS_REQUEST_WITHDRAWN, null, requestId,
                "access request withdrawn");
        return toResponses(List.of(request)).getFirst();
    }

    /**
     * The open requests about a vault and its folders that the caller may decide — all of them for
     * a vault manager or an administrator, only a folder's for someone who manages just that folder.
     */
    @Transactional(readOnly = true)
    public List<AccessRequestResponse> pendingForVault(AuthPrincipal principal, UUID vaultId) {
        if (principal.role() == Role.ADMINISTRATOR) {
            if (!vaultRepository.existsById(vaultId)) {
                throw new ApiException(ErrorCode.VAULT_NOT_FOUND);
            }
        } else {
            accessControl.requireEntry(principal, vaultId);
        }
        var decidable = requestRepository
                .findAllByVaultIdAndStatusOrderByCreatedAtAsc(vaultId, AccessRequestStatus.PENDING)
                .stream()
                .filter(request -> mayDecide(principal, request))
                .toList();
        return toResponses(decidable);
    }

    /**
     * Grants what was asked for — level and time limit — and closes the request. More for a while
     * on top of what the requester has becomes a temporary upgrade that falls back afterwards.
     */
    @Transactional
    public AccessRequestResponse approve(AuthPrincipal principal, UUID requestId) {
        var request = findDecidable(principal, requestId);
        var vault = vaultRepository
                .findById(request.getVaultId())
                .orElseThrow(() -> new ApiException(ErrorCode.VAULT_NOT_FOUND));
        if (vault.isArchived()) {
            throw new ApiException(ErrorCode.VAULT_ARCHIVED);
        }
        var until = request.getRequestedUntil();
        if (until != null && !until.isAfter(Instant.now())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The requested end date has already passed");
        }
        var requester = userRepository
                .findById(request.getRequesterId())
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        if (requester.getRole() == Role.AUDITOR) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Auditors never get access to secrets");
        }
        var resource = new ResourceRef(request.getResourceType(), request.getResourceId());
        var asRequester = new AuthPrincipal(requester.requireId(), requester.getEmail(), requester.getRole());
        // Never lower what the requester got in the meantime: only grant if they do not have it yet.
        if (!accessControl.levelOf(asRequester, resource).includes(request.getAccessLevel())) {
            accessControl.grant(requester.requireId(), resource, request.getAccessLevel(), until);
        }
        close(request, AccessRequestStatus.APPROVED, principal);
        log.info("Access request {} approved by {}", requestId, principal.userId());
        publish(principal.userId(), AuditAction.ACCESS_REQUEST_APPROVED, request.getResourceType(),
                request.getResourceId(), "access request approved");
        return toResponses(List.of(request)).getFirst();
    }

    /** Closes the request without giving access. */
    @Transactional
    public AccessRequestResponse deny(AuthPrincipal principal, UUID requestId) {
        var request = findDecidable(principal, requestId);
        close(request, AccessRequestStatus.DENIED, principal);
        log.info("Access request {} denied by {}", requestId, principal.userId());
        publish(principal.userId(), AuditAction.ACCESS_REQUEST_DENIED, request.getResourceType(),
                request.getResourceId(), "access request denied");
        return toResponses(List.of(request)).getFirst();
    }

    private void publish(UUID actorId, AuditAction action, @Nullable ResourceType targetType,
                         @Nullable UUID targetId, String details) {
        if (auditEvents != null) {
            auditEvents.publish(actorId, action, targetType, targetId, details);
        }
    }

    /** The vault a requested resource lies in: the vault itself, or the folder's vault. */
    private UUID vaultOf(ResourceRef resource) {
        return switch (resource.type()) {
            case VAULT -> resource.id();
            case FOLDER -> folderRepository
                    .findById(resource.id())
                    .map(folder -> folder.getVaultId())
                    .orElseThrow(() -> new ApiException(ErrorCode.FOLDER_NOT_FOUND));
            case PROJECT, SECRET -> throw new ApiException(
                    ErrorCode.VALIDATION_FAILED, "Access can be requested on a vault or a folder");
        };
    }

    /**
     * Who decides — the same people who manage access there (rule 5): MANAGE on the vault or the
     * folder, own or inherited, or an administrator outside personal vaults.
     */
    private boolean mayDecide(AuthPrincipal principal, AccessRequest request) {
        if (principal.role() == Role.ADMINISTRATOR) {
            return vaultRepository
                    .findById(request.getVaultId())
                    .map(vault -> vault.getType() != VaultType.PERSONAL)
                    .orElse(false);
        }
        var resource = new ResourceRef(request.getResourceType(), request.getResourceId());
        return accessControl.levelOf(principal, resource).includes(AccessLevel.MANAGE);
    }

    private AccessRequest findDecidable(AuthPrincipal principal, UUID requestId) {
        var request = requestRepository
                .findById(requestId)
                .orElseThrow(() -> new ApiException(ErrorCode.ACCESS_REQUEST_NOT_FOUND));
        if (!mayDecide(principal, request)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        requirePending(request);
        return request;
    }

    private static void requirePending(AccessRequest request) {
        if (request.getStatus() != AccessRequestStatus.PENDING) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "This request has already been decided");
        }
    }

    private static void close(AccessRequest request, AccessRequestStatus status, AuthPrincipal decidedBy) {
        request.setStatus(status);
        request.setDecidedBy(decidedBy.userId());
        request.setDecidedAt(Instant.now());
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Adds the names the frontend shows — requester e-mail, vault name, folder name — in three lookups. */
    private List<AccessRequestResponse> toResponses(List<AccessRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> emails = userRepository
                .findAllById(requests.stream().map(AccessRequest::getRequesterId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::requireId, User::getEmail));
        Map<UUID, String> vaultNames = vaultRepository
                .findAllById(requests.stream().map(AccessRequest::getVaultId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Vault::requireId, Vault::getName));
        Map<UUID, String> folderNames = folderRepository
                .findAllById(requests.stream()
                        .filter(request -> request.getResourceType() == ResourceType.FOLDER)
                        .map(AccessRequest::getResourceId)
                        .distinct()
                        .toList())
                .stream()
                .collect(Collectors.toMap(folder -> folder.requireId(), folder -> folder.getName()));
        return requests.stream()
                .map(request -> new AccessRequestResponse(
                        request.requireId(),
                        request.getRequesterId(),
                        emails.getOrDefault(request.getRequesterId(), ""),
                        request.getResourceType(),
                        request.getResourceId(),
                        request.getVaultId(),
                        vaultNames.getOrDefault(request.getVaultId(), ""),
                        request.getResourceType() == ResourceType.FOLDER
                                ? folderNames.get(request.getResourceId())
                                : null,
                        request.getAccessLevel(),
                        request.getReason(),
                        request.getRequestedUntil(),
                        request.getStatus(),
                        Objects.requireNonNull(request.getCreatedAt()),
                        request.getDecidedAt()))
                .toList();
    }
}
