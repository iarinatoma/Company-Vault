package com.example.template.audit.repository;

import com.example.template.audit.model.AuditEvent;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface AuditEventRepository extends Repository<AuditEvent, UUID> {
    AuditEvent save(AuditEvent event);
}
