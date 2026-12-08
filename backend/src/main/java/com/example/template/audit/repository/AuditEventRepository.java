package com.example.template.audit.repository;

import com.example.template.audit.model.AuditEvent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/**
 * Deliberately exposes insert and read operations only. This repository has no update or delete API.
 */
public interface AuditEventRepository extends Repository<AuditEvent, UUID> {

    AuditEvent save(AuditEvent event);

    Optional<AuditEvent> findById(UUID id);

    List<AuditEvent> findAll();

    Page<AuditEvent> findAll(Pageable pageable);

    List<AuditEvent> findAllByActorIdOrderByCreatedAtDesc(UUID actorId);

    Page<AuditEvent> findAllByActorId(UUID actorId, Pageable pageable);
}
