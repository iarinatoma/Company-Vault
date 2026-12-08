package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceRef;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One row of "who has access to this?": a user's effective level on a resource, the resource the
 * deciding grant sits on (the resource itself, its folder or its vault) and the group it came
 * from — {@code null} when it is the user's own grant.
 */
public record EffectiveAccess(UUID userId, AccessLevel level, ResourceRef grantedOn, @Nullable UUID viaGroupId) {}