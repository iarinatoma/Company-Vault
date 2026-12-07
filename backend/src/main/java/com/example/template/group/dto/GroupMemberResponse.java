package com.example.template.group.dto;

import java.time.Instant;
import java.util.UUID;

/** A user in a group, with the time they were added. */
public record GroupMemberResponse(UUID userId, String email, Instant addedAt) {}