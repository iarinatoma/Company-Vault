package com.example.template.access.repository;

import com.example.template.access.model.AccessRequest;
import com.example.template.access.model.AccessRequestStatus;
import com.example.template.shared.security.ResourceType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccessRequestRepository extends JpaRepository<AccessRequest, UUID> {

    /** "My requests", newest first. */
    List<AccessRequest> findAllByRequesterIdOrderByCreatedAtDesc(UUID requesterId);

    /** The requests about one vault and its folders in one state, oldest first — the managers' inbox. */
    List<AccessRequest> findAllByVaultIdAndStatusOrderByCreatedAtAsc(UUID vaultId, AccessRequestStatus status);

    /** Is there already an open request of this person for this resource? */
    boolean existsByRequesterIdAndResourceTypeAndResourceIdAndStatus(
            UUID requesterId, ResourceType resourceType, UUID resourceId, AccessRequestStatus status);
}
