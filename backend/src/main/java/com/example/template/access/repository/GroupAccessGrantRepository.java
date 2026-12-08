package com.example.template.access.repository;

import com.example.template.access.model.GroupAccessGrant;
import com.example.template.shared.security.ResourceType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface GroupAccessGrantRepository extends JpaRepository<GroupAccessGrant, UUID> {

    /** The grant of one group on one resource, if any. */
    Optional<GroupAccessGrant> findByGroupIdAndResourceTypeAndResourceId(
            UUID groupId, ResourceType resourceType, UUID resourceId);

    /** The grants of several groups (a user's groups) on one resource — used to compute a user's level. */
    List<GroupAccessGrant> findAllByGroupIdInAndResourceTypeAndResourceId(
            Collection<UUID> groupIds, ResourceType resourceType, UUID resourceId);

    /** The grants of several groups on one kind of resource — "which vaults can I see through my groups?". */
    List<GroupAccessGrant> findAllByGroupIdInAndResourceType(Collection<UUID> groupIds, ResourceType resourceType);

    /** Every group with a grant on one resource — for the members list. */
    List<GroupAccessGrant> findAllByResourceTypeAndResourceId(ResourceType resourceType, UUID resourceId);

    /** Group grants whose time limit has passed — removed by {@code AccessGrantExpiry}. */
    List<GroupAccessGrant> findAllByExpiresAtBefore(Instant moment);

    /** Used when a group is deleted, before the group row goes. */
    @Modifying
    @Query("delete from GroupAccessGrant g where g.groupId = :groupId")
    int deleteAllByGroupId(UUID groupId);

    /** Removes all group grants attached to a resource that is being deleted. */
    @Modifying
    @Query("delete from GroupAccessGrant g where g.resourceType = :resourceType and g.resourceId = :resourceId")
    int deleteAllByResource(ResourceType resourceType, UUID resourceId);
}