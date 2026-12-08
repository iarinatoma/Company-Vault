package com.example.template.vault.repository;

import com.example.template.vault.model.ProjectCreationRequest;
import com.example.template.vault.model.ProjectCreationRequestStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectCreationRequestRepository extends JpaRepository<ProjectCreationRequest, UUID> {

    boolean existsByRequesterIdAndNameIgnoreCaseAndStatus(
            UUID requesterId, String name, ProjectCreationRequestStatus status);

    List<ProjectCreationRequest> findAllByRequesterIdOrderByCreatedAtDesc(UUID requesterId);

    List<ProjectCreationRequest> findAllByStatusOrderByCreatedAtAsc(ProjectCreationRequestStatus status);
}