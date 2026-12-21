package com.example.template.share.repository;

import com.example.template.share.model.ShareLink;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShareLinkRepository extends JpaRepository<ShareLink, UUID> {

    List<ShareLink> findAllBySecretIdOrderByCreatedAtDesc(UUID secretId);

    Optional<ShareLink> findByIdAndSecretId(UUID id, UUID secretId);

    Optional<ShareLink> findByTokenHash(String tokenHash);

    /**
     * Uses up one view in a single statement — only while the link is still active — so two
     * people opening the link at the same moment can never get more views than allowed.
     * Returns 1 if a view was used, 0 if the link is unknown, expired or used up.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ShareLink l set l.viewCount = l.viewCount + 1, l.updatedAt = :now "
            + "where l.tokenHash = :tokenHash and l.viewCount < l.maxViews and l.expiresAt > :now")
    int consumeView(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    /** Removes links that can never open again (expired or all views used). */
    @Modifying
    @Query("delete from ShareLink l where l.expiresAt <= :now or l.viewCount >= l.maxViews")
    int deleteUnusable(@Param("now") Instant now);

    /** Deletes every link of a secret, e.g. when the secret is moved to the trash. */
    @Modifying
    @Query("delete from ShareLink l where l.secretId = :secretId")
    int deleteAllBySecretId(@Param("secretId") UUID secretId);
}