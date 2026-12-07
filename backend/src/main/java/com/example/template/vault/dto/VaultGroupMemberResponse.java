package com.example.template.vault.dto;

import com.example.template.shared.security.AccessLevel;
import java.util.UUID;

/** A group with access to a vault — every member of the group gets at least this level. */
public record VaultGroupMemberResponse(UUID groupId, String name, AccessLevel accessLevel) {}