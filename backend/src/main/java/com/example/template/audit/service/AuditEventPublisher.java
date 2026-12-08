package com.example.template.audit.service;

import com.example.template.audit.event.AuditEventPublished;
import com.example.template.audit.model.AuditAction;
import com.example.template.shared.security.ResourceType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditEventPublisher {
    private final ApplicationEventPublisher events;

    public AuditEventPublisher(ApplicationEventPublisher events) {
        this.events = events;
    }

    public void publish(
            @Nullable UUID actorId,
            @Nullable String actorEmail,
            AuditAction action,
            @Nullable ResourceType targetType,
            @Nullable UUID targetId,
            @Nullable UUID projectId,
            @Nullable String details) {
        events.publishEvent(new AuditEventPublished(
                actorId, actorEmail, action, targetType, targetId, projectId,
                requestIp(), requestUserAgent(), details));
    }

    private static @Nullable String requestIp() {
        var request = currentRequest();
        return request == null ? null : request.getRemoteAddr();
    }

    private static @Nullable String requestUserAgent() {
        var request = currentRequest();
        if (request == null || request.getHeader("User-Agent") == null) {
            return null;
        }
        String value = request.getHeader("User-Agent");
        return value.length() <= 500 ? value : value.substring(0, 500);
    }

    private static @Nullable HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest() : null;
    }
}
