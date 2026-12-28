package com.example.template.audit.repository;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.model.AuditEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.jspecify.annotations.Nullable;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    @Query("""
            select event from AuditEvent event
            where (:actorId is null or event.actorId = :actorId)
              and (:actorEmail is null or lower(event.actorEmail) like lower(concat('%', :actorEmail, '%')))
              and (:projectId is null or event.projectId = :projectId)
              and (:action is null or event.action = :action)
              and (:from is null or event.createdAt >= :from)
              and (:to is null or event.createdAt <= :to)
            """)
    Page<AuditEvent> filtered(
            @Param("actorId") @Nullable UUID actorId,
            @Param("actorEmail") @Nullable String actorEmail,
            @Param("projectId") @Nullable UUID projectId,
            @Param("action") @Nullable AuditAction action,
            @Param("from") @Nullable Instant from,
            @Param("to") @Nullable Instant to,
            Pageable pageable);

    @Query("""
            select event from AuditEvent event
            where (:actorId is null or event.actorId = :actorId)
              and (:actorEmail is null or lower(event.actorEmail) like lower(concat('%', :actorEmail, '%')))
              and (:projectId is null or event.projectId = :projectId)
              and (:action is null or event.action = :action)
              and (:from is null or event.createdAt >= :from)
              and (:to is null or event.createdAt <= :to)
            order by event.createdAt desc
            """)
    java.util.List<AuditEvent> filteredList(
            @Param("actorId") @Nullable UUID actorId,
            @Param("actorEmail") @Nullable String actorEmail,
            @Param("projectId") @Nullable UUID projectId,
            @Param("action") @Nullable AuditAction action,
            @Param("from") @Nullable Instant from,
            @Param("to") @Nullable Instant to);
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
