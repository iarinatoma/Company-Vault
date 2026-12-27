package com.example.template.secret.repository;

import com.example.template.secret.model.Secret;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SecretRepository extends JpaRepository<Secret, UUID> {

    List<Secret> findAllByVaultIdOrderByNameAsc(UUID vaultId);

    Optional<Secret> findByIdAndVaultId(UUID id, UUID vaultId);

    /**
     * Deletes all secret rows of a vault being deleted — live and trashed. Native, because the
     * entity's {@code @SQLRestriction} would otherwise leave the trashed ones behind.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "delete from secrets where vault_id = :vaultId", nativeQuery = true)
    void deleteAllByVaultId(@Param("vaultId") UUID vaultId);
    long countByVaultIdAndFolderId(UUID vaultId, UUID folderId);

    /**
     * Live secrets per vault, for the admin overview. Trashed ones are not counted: the entity's
     * {@code @SQLRestriction} applies here too. A vault without secrets has no row.
     */
    @Query("select s.vaultId as vaultId, count(s) as secretCount from Secret s group by s.vaultId")
    List<VaultSecretCount> countPerVault();

    @Modifying
    @Query("update Secret s set s.folderId = null where s.vaultId = :vaultId and s.folderId = :folderId")
    void clearFolderId(@Param("vaultId") UUID vaultId, @Param("folderId") UUID folderId);

    Map<Object, Object> findAllByFolderIdOrderByNameAsc(UUID folderId);

    // --- Trash: native queries, because the entity's @SQLRestriction hides trashed secrets ---

    /** The trash of a vault, most recently deleted first. */
    @Query(
            value = "select * from secrets where vault_id = :vaultId and deleted_at is not null "
                    + "order by deleted_at desc",
            nativeQuery = true)
    List<Secret> findTrashByVaultId(@Param("vaultId") UUID vaultId);

    /** Takes a secret out of the trash; returns 0 if it is not in this vault's trash. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = "update secrets set deleted_at = null, deleted_by = null, updated_at = :now, "
                    + "updated_by = :userId, version = version + 1 "
                    + "where id = :id and vault_id = :vaultId and deleted_at is not null",
            nativeQuery = true)
    int restoreFromTrash(
            @Param("id") UUID id,
            @Param("vaultId") UUID vaultId,
            @Param("userId") UUID userId,
            @Param("now") Instant now);

    /** Deletes one secret of this vault's trash for good; returns 0 if it is not in the trash. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = "delete from secrets where id = :id and vault_id = :vaultId and deleted_at is not null",
            nativeQuery = true)
    int deleteFromTrash(@Param("id") UUID id, @Param("vaultId") UUID vaultId);

    /** The ids of the secrets the next purge removes, so their grants can be removed with them. */
    @Query(value = "select id from secrets where deleted_at is not null and deleted_at < :cutoff", nativeQuery = true)
    List<UUID> findIdsTrashedBefore(@Param("cutoff") Instant cutoff);

    /** Deletes for good every secret that has been in the trash since before {@code cutoff}. */
    @Modifying
    @Query(value = "delete from secrets where deleted_at is not null and deleted_at < :cutoff", nativeQuery = true)
    int deleteTrashedBefore(@Param("cutoff") Instant cutoff);
}