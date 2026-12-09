package com.example.template.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.model.AuditEvent;
import com.example.template.audit.repository.AuditEventRepository;
import com.example.template.shared.error.ApiException;
import com.example.template.shared.error.ErrorCode;
import com.example.template.shared.security.AuthPrincipal;
import com.example.template.shared.security.ResourceType;
import com.example.template.shared.security.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AuditEventServiceTest {

    private final AuditEventRepository repository = mock(AuditEventRepository.class);
    private final AuditEventPublisher publisher = mock(AuditEventPublisher.class);
    private final AuditEventService service = new AuditEventService(repository, publisher);

    @Test
    void exportCsvFormatsRowsEscapesFormulasAndPublishesExportAuditEvent() {
        var auditor = new AuthPrincipal(UUID.randomUUID(), "auditor@company.com", Role.AUDITOR);
        var projectId = UUID.randomUUID();
        var event = new AuditEvent(
                UUID.randomUUID(),
                "alice@company.com",
                AuditAction.SECRET_VIEWED,
                ResourceType.SECRET,
                UUID.randomUUID(),
                projectId,
                "127.0.0.1",
                "Mozilla/5.0",
                "=cmd|' /C calc'!A0 \"quoted\"");
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(event, "createdAt", Instant.parse("2026-12-08T10:15:30Z"));

        when(repository.filteredList(any(), any(), eq(projectId), eq(AuditAction.SECRET_VIEWED), any(), any()))
                .thenReturn(List.of(event));

        String csv = service.exportCsv(auditor, null, null, projectId, "SECRET_VIEWED", null, null);

        assertThat(csv).startsWith("\uFEFFid,at,actorId,actorEmail,action,targetType,targetId,projectId,ipAddress,userAgent,details\n");
        assertThat(csv).contains("\"alice@company.com\"");
        assertThat(csv).contains("\"'=cmd|' /C calc'!A0 \"\"quoted\"\"\"");

        verify(publisher).publish(
                eq(auditor.userId()),
                eq("auditor@company.com"),
                eq(AuditAction.EXPORT),
                eq(null),
                eq(null),
                eq(projectId),
                any());
    }

    @Test
    void exportCsvForbidsNonAuditorUsers() {
        var projectOwner = new AuthPrincipal(UUID.randomUUID(), "owner@company.com", Role.PROJECT_OWNER);

        assertThatThrownBy(() -> service.exportCsv(projectOwner, null, null, null, null, null, null))
                .isInstanceOf(ApiException.class)
                .hasMessage(ErrorCode.FORBIDDEN.defaultMessage());
    }
}