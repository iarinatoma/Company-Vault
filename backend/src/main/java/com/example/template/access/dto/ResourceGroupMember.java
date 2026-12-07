package com.example.template.access.dto;

import com.example.template.shared.security.AccessLevel;
import java.util.UUID;

/** A group with a grant on a resource and its level — the group half of "who has access?". */
public record ResourceGroupMember(UUID groupId, AccessLevel level) {}