package com.example.template.secret.repository;

import com.example.template.secret.model.SecretVersion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SecretVersionRepository extends JpaRepository<SecretVersion, UUID> {

    /** The version history of a secret, newest first. */
    List<SecretVersion> findAllBySecretIdOrderByVersionNumberDesc(UUID secretId);

    Optional<SecretVersion> findByIdAndSecretId(UUID id, UUID secretId);

    /** The highest version number of a secret so far; 0 if it has no versions yet. */
    @Query("select coalesce(max(v.versionNumber), 0) from SecretVersion v where v.secretId = :secretId")
    int findLatestVersionNumber(@Param("secretId") UUID secretId);
}