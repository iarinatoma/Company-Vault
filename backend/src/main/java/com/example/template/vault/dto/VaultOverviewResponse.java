package com.example.template.vault.dto;

import com.example.template.vault.model.VaultType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One row of the administrators' overview of all vaults (spec 4.7) — metadata only, never a
 * secret value. {@code ownerEmails}: users with MANAGE on the vault; {@code memberCount}: users who
 * reach it directly or through a group (auditors never count); {@code secretCount}: live secrets,
 * the trash not included.
 */
public record VaultOverviewResponse(
        UUID id,
        String name,
        @Nullable String description,
        VaultType type,
        boolean archived,
        List<String> ownerEmails,
        int memberCount,
        int groupCount,
        long secretCount,
        @Nullable String createdByEmail,
        Instant createdAt) {}