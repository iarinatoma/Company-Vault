package com.example.template.secret.event;

import java.util.UUID;

/**
 * Published when a secret is moved to the trash, inside the same transaction. Listeners remove
 * whatever would let someone keep reaching it — e.g. its one-time share links — so restoring the
 * secret later never brings them back.
 */
public record SecretTrashedEvent(UUID secretId, UUID vaultId) {}