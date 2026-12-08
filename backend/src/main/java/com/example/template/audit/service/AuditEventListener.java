package com.example.template.audit.service;

import com.example.template.audit.event.AuditEventPublished;
import com.example.template.audit.model.AuditEvent;
import com.example.template.audit.repository.AuditEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AuditEventListener {
    private final AuditEventRepository auditEvents;

    public AuditEventListener(AuditEventRepository auditEvents) {
        this.auditEvents = auditEvents;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEvent(AuditEventPublished published) {
        auditEvents.save(new AuditEvent(
                published.actorId(),
                published.actorEmail(),
                published.action(),
                published.targetType(),
                published.targetId(),
                published.projectId(),
                published.ipAddress(),
                published.userAgent(),
                published.details()));
    }
}
