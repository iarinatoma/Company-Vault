package com.example.template.vault.repository;

import com.example.template.vault.model.Vault;
import com.example.template.vault.model.VaultType;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VaultRepository extends JpaRepository<Vault, UUID> {

    /** How many vaults of one type exist — the overview only counts the personal ones. */
    long countByType(VaultType type);

    /** Every active vault — the admin overview (metadata only). */
    List<Vault> findAllByArchivedFalseOrderByNameAsc();

    /** The active vaults among the given ids — the vaults a user has a grant on. */
    List<Vault> findAllByIdInAndArchivedFalseOrderByNameAsc(Collection<UUID> ids);
}