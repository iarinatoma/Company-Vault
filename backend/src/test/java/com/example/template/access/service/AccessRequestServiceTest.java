package com.example.template.access.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccessRequestService")
class AccessRequestServiceTest {

    @Mock
    private AccessRequestRepository requestRepository;

    @Mock
    private AccessControl accessControl;

    @Mock
    private VaultRepository vaultRepository;

    @Mock
    private FolderRepository folderRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AccessRequestService service;

    private static final UUID VAULT_ID = UUID.randomUUID();
    private static final ResourceRef VAULT = new ResourceRef(ResourceType.VAULT, VAULT_ID);
    private static final AuthPrincipal REQUESTER = new AuthPrincipal(UUID.randomUUID(), "lob@example.com", Role.MEMBER);
    private static final AuthPrincipal MANAGER = new AuthPrincipal(UUID.randomUUID(), "dob@example.com", Role.MEMBER);

    private static Vault vault(VaultType type) {
        var vault = new Vault();
        vault.setName("Billing");
        vault.setType(type);
        ReflectionTestUtils.setField(vault, "id", VAULT_ID);
        return vault;
    }

    private static CreateAccessRequestRequest askForRead() {
        return new CreateAccessRequestRequest(ResourceType.VAULT, VAULT_ID, AccessLevel.READ, "Quarterly report", null);
    }

    private static AccessRequest pendingRequest(@org.jspecify.annotations.Nullable Instant until) {
        var request = new AccessRequest();
        request.setRequesterId(REQUESTER.userId());
        request.setVaultId(VAULT_ID);
        request.setResourceType(ResourceType.VAULT);
        request.setResourceId(VAULT_ID);
        request.setAccessLevel(AccessLevel.READ);
        request.setRequestedUntil(until);
        request.setStatus(AccessRequestStatus.PENDING);
        ReflectionTestUtils.setField(request, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(request, "createdAt", Instant.now());
        return request;
    }

    @Test
    @DisplayName("a personal vault cannot be asked for")
    void create_personalVault_isRejected() {
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(vault(VaultType.PERSONAL)));

        assertThatThrownBy(() -> service.create(REQUESTER, askForRead()))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("someone who cannot enter the vault cannot ask for anything in it")
    void create_outsider_isForbidden() {
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(vault(VaultType.PROJECT)));
        org.mockito.Mockito.doThrow(new ApiException(ErrorCode.FORBIDDEN))
                .when(accessControl)
                .requireEntry(REQUESTER, VAULT_ID);

        assertThatThrownBy(() -> service.create(REQUESTER, askForRead()))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(requestRepository, never()).save(any());
    }

    @Test
    @DisplayName("an auditor cannot ask for access")
    void create_asAuditor_isForbidden() {
        var auditor = new AuthPrincipal(UUID.randomUUID(), "audit@example.com", Role.AUDITOR);

        assertThatThrownBy(() -> service.create(auditor, askForRead()))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("a second open request for the same vault is refused")
    void create_whileOnePending_isConflict() {
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(vault(VaultType.PROJECT)));
        when(accessControl.levelOf(REQUESTER, VAULT)).thenReturn(AccessLevel.NO_ACCESS);
        when(requestRepository.existsByRequesterIdAndResourceTypeAndResourceIdAndStatus(
                        REQUESTER.userId(), ResourceType.VAULT, VAULT_ID, AccessRequestStatus.PENDING))
                .thenReturn(true);

        assertThatThrownBy(() -> service.create(REQUESTER, askForRead()))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.ACCESS_REQUEST_ALREADY_PENDING);
    }

    @Test
    @DisplayName("approving gives the requested level until the requested day and closes the request")
    void approve_grantsRequestedLevelAndEndDate() {
        Instant until = Instant.now().plus(Duration.ofDays(7));
        var request = pendingRequest(until);
        var requesterUser = new User();
        requesterUser.setEmail(REQUESTER.email());
        requesterUser.setRole(Role.MEMBER);
        ReflectionTestUtils.setField(requesterUser, "id", REQUESTER.userId());
        when(requestRepository.findById(request.requireId())).thenReturn(Optional.of(request));
        when(accessControl.levelOf(MANAGER, VAULT)).thenReturn(AccessLevel.MANAGE);
        when(vaultRepository.findById(VAULT_ID)).thenReturn(Optional.of(vault(VaultType.PROJECT)));
        when(userRepository.findById(REQUESTER.userId())).thenReturn(Optional.of(requesterUser));
        when(accessControl.levelOf(REQUESTER, VAULT)).thenReturn(AccessLevel.NO_ACCESS);
        when(userRepository.findAllById(any())).thenReturn(List.of(requesterUser));
        when(vaultRepository.findAllById(any())).thenReturn(List.of(vault(VaultType.PROJECT)));

        var response = service.approve(MANAGER, request.requireId());

        verify(accessControl).grant(REQUESTER.userId(), VAULT, AccessLevel.READ, until);
        assertThat(response.status()).isEqualTo(AccessRequestStatus.APPROVED);
        assertThat(request.getDecidedBy()).isEqualTo(MANAGER.userId());
    }

    @Test
    @DisplayName("someone without MANAGE cannot approve")
    void approve_withoutManage_isForbidden() {
        var request = pendingRequest(null);
        when(requestRepository.findById(request.requireId())).thenReturn(Optional.of(request));
        when(accessControl.levelOf(REQUESTER, VAULT)).thenReturn(AccessLevel.NO_ACCESS);

        assertThatThrownBy(() -> service.approve(REQUESTER, request.requireId()))
                .extracting(exception -> ((ApiException) exception).errorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(accessControl, never()).grant(any(), any(), any(), any());
    }
}
