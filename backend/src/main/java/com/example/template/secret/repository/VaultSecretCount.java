package com.example.template.secret.repository;

import java.util.UUID;

/** How many live secrets one vault has — a row of {@link SecretRepository#countPerVault()}. */
public interface VaultSecretCount {

    UUID getVaultId();

    long getSecretCount();
}