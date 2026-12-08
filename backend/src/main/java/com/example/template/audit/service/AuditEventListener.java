package com.example.template.audit.service;

import com.example.template.audit.event.AuditEventPublished;
import com.example.template.audit.model.AuditEvent;
import com.example.template.audit.repository.AuditEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AuditEventListener {
    private final AuditEventRepository auditEvents;

    public AuditEventListener(AuditEventRepository auditEvents) {
        this.auditEvents = auditEvents;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEvent(AuditEventPublished published) {
        String ipAddress = published.ipAddress();
        String userAgent = published.userAgent();
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            if (ipAddress == null) {
                ipAddress = request.getRemoteAddr();
            }
            if (userAgent == null) {
                userAgent = request.getHeader("User-Agent");
                if (userAgent != null && userAgent.length() > 500) {
                    userAgent = userAgent.substring(0, 500);
                }
            }
        }
        auditEvents.save(new AuditEvent(
                published.actorId(),
                published.action(),
                published.targetType(),
                published.targetId(),
                ipAddress,
                userAgent,
                published.details()));
    }
}
