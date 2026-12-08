package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Complete "Who has access?" view for a vault, folder, or secret:
 * effective user access (direct, inherited, or via group), group grants, and explicit NO_ACCESS overrides.
 */
public record ResourceAccessOverviewResponse(
        ResourceType resourceType,
        UUID resourceId,
        List<UserAccessEntry> users,
        List<GroupAccessEntry> groups,
        List<BlockedOverrideEntry> overrides) {

    public record UserAccessEntry(
            UUID userId,
            String email,
            AccessLevel level,
            ResourceType grantedOnType,
            UUID grantedOnId,
            @Nullable UUID viaGroupId,
            @Nullable String viaGroupName,
            @Nullable Instant expiresAt,
            @Nullable AccessLevel fallbackLevel,
            boolean directOnResource,
            boolean canRevokeDirect,
            boolean canBlockOverride) {}

    public record GroupAccessEntry(
            UUID groupId,
            String name,
            AccessLevel level,
            ResourceType grantedOnType,
            UUID grantedOnId,
            @Nullable Instant expiresAt,
            @Nullable AccessLevel fallbackLevel,
            boolean directOnResource,
            boolean canRevokeDirect,
            boolean canBlockOverride) {}

    public record BlockedOverrideEntry(
            String principalType, // "USER" or "GROUP"
            UUID principalId,
            String label) {}
}