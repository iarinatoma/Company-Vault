package com.example.template.secret.dto;

import com.example.template.shared.security.AccessLevel;
import com.example.template.shared.security.ResourceType;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One person who can see a secret (spec 4.4: list "who has access to this secret"): their effective
 * level, where it comes from — the secret itself, its folder or the vault — and the group that gives
 * it, or {@code null} when it is their own grant.
 */
public record SecretAccessResponse(
        UUID userId, String email, AccessLevel accessLevel, ResourceType grantedOn, @Nullable String viaGroup) {}