package com.example.template.secret.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.SecretTrashApiClient;
import com.example.template.integration.support.ShareLinkApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.example.template.secret.service.SecretTrashService;
import com.github.database.rider.core.api.dataset.DataSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * No {@code @Nested} groups here on purpose: database-rider resolves {@code @DataSet} via
 * {@code Class#getAnnotation}, which never sees the annotation of an enclosing class.
 */
@DataSet("datasets/secret-trash.yml")
@DisplayName("Secret trash API")
class SecretTrashControllerIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.TRASH_VAULT_ID.toString();

    @Autowired
    private SecretTrashService secretTrashService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AuthApiClient authApi;
    private SecretApiClient secretApi;
    private SecretTrashApiClient trashApi;
    private ShareLinkApiClient shareApi;
    private VaultApiClient vaultApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
        trashApi = new SecretTrashApiClient(restTemplate);
        shareApi = new ShareLinkApiClient(restTemplate);
        vaultApi = new VaultApiClient(restTemplate);
    }

    private String manager() {
        return authApi.accessTokenFor(TestUsers.TRASH_MANAGER_EMAIL, TestUsers.PASSWORD);
    }

    /** Creates a secret and moves it to the trash; returns its id. */
    private String trashedSecret(String token, String name, String value) {
        var created = secretApi.create(token, VAULT, name, value);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = bodyOf(created).get("id").asString();
        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        return id;
    }

    private static List<String> idsOf(JsonNode items) {
        var ids = new ArrayList<String>();
        items.forEach(item -> ids.add(item.get("id").asString()));
        return ids;
    }

    @Test
    @DisplayName("a deleted secret leaves every list and lookup and waits in the trash for 30 days")
    void delete_movesTheSecretToTheTrash() {
        String token = manager();
        String id = trashedSecret(token, "Old mail", "pa55word");

        assertThat(idsOf(bodyOf(secretApi.list(token, VAULT)))).doesNotContain(id);
        assertThat(secretApi.reveal(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        var trash = trashApi.list(token, VAULT);
        assertThat(trash.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(idsOf(bodyOf(trash))).containsExactly(id);
        JsonNode item = bodyOf(trash).get(0);
        assertThat(item.get("name").asString()).isEqualTo("Old mail");
        assertThat(item.get("deletedByEmail").asString()).isEqualTo(TestUsers.TRASH_MANAGER_EMAIL);
        assertThat(item.has("value")).isFalse();
        Instant deletedAt = Instant.parse(item.get("deletedAt").asString());
        Instant purgeAt = Instant.parse(item.get("purgeAt").asString());
        assertThat(Duration.between(deletedAt, purgeAt)).isEqualTo(Duration.ofDays(30));
    }

    @Test
    @DisplayName("restoring brings the secret back with its value; it cannot be restored twice")
    void restore_bringsTheSecretBack() {
        String token = manager();
        String id = trashedSecret(token, "Wi-Fi", "office-wifi");

        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        var revealed = secretApi.reveal(token, VAULT, id);
        assertThat(revealed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(revealed).get("value").asString()).isEqualTo("office-wifi");
        assertThat(idsOf(bodyOf(secretApi.list(token, VAULT)))).contains(id);
        assertThat(bodyOf(trashApi.list(token, VAULT)).size()).isZero();
        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("deleting for good empties the trash for that secret; it cannot be restored anymore")
    void deleteForGood_removesTheSecret() {
        String token = manager();
        String id = trashedSecret(token, "Temp", "s3cr3t");

        assertThat(trashApi.deleteForGood(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(bodyOf(trashApi.list(token, VAULT)).size()).isZero();
        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        Integer rows = jdbcTemplate.queryForObject(
                "select count(*) from secrets where id = ?", Integer.class, UUID.fromString(id));
        assertThat(rows).isZero();
    }

    @Test
    @DisplayName("only vault managers see and change the trash")
    void trash_needsManageOnTheVault() {
        String id = trashedSecret(manager(), "Temp", "s3cr3t");
        String writer = authApi.accessTokenFor(TestUsers.TRASH_WRITER_EMAIL, TestUsers.PASSWORD);

        assertThat(trashApi.list(writer, VAULT).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(trashApi.restore(writer, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(trashApi.deleteForGood(writer, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(trashApi.list(null, VAULT).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("share links of a deleted secret stop working and do not come back after restoring")
    void delete_endsSharing_evenAfterRestore() {
        String token = manager();
        var created = secretApi.create(token, VAULT, "Shared", "s3cr3t");
        String id = bodyOf(created).get("id").asString();
        String linkToken = bodyOf(shareApi.create(token, VAULT, id, 60, 5)).get("token").asString();

        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(shareApi.redeem(linkToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(shareApi.redeem(linkToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("a secret's own restriction survives the trash and goes only with the secret itself")
    void restore_keepsTheSecretsOwnGrants() {
        String token = manager();
        String writer = authApi.accessTokenFor(TestUsers.TRASH_WRITER_EMAIL, TestUsers.PASSWORD);
        String id = bodyOf(secretApi.create(token, VAULT, "Root", "s3cr3t")).get("id").asString();
        jdbcTemplate.update(
                "insert into access_grants (id, created_at, updated_at, version, user_id, resource_type,"
                        + " resource_id, access_level) select ?, now(), now(), 0, id, 'SECRET', ?, 'NO_ACCESS'"
                        + " from users where email = ?",
                UUID.randomUUID(), UUID.fromString(id), TestUsers.TRASH_WRITER_EMAIL);
        assertThat(secretApi.reveal(writer, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.reveal(writer, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trashApi.deleteForGood(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        Integer grants = jdbcTemplate.queryForObject(
                "select count(*) from access_grants where resource_id = ?", Integer.class, UUID.fromString(id));
        assertThat(grants).isZero();
    }

    @Test
    @DisplayName("the nightly job deletes what stayed in the trash longer than the retention period")
    void deleteExpired_removesOnlyOldTrash() {
        String token = manager();
        String old = trashedSecret(token, "Old", "s3cr3t");
        String recent = trashedSecret(token, "Recent", "s3cr3t");
        jdbcTemplate.update(
                "update secrets set deleted_at = now() - interval '31 days' where id = ?", UUID.fromString(old));

        secretTrashService.deleteExpired();

        assertThat(idsOf(bodyOf(trashApi.list(token, VAULT)))).containsExactly(recent);
    }

    @Test
    @DisplayName("a vault with secrets in its trash can still be deleted for good")
    void deleteVault_alsoDeletesItsTrash() {
        String token = manager();
        trashedSecret(token, "Old", "s3cr3t");

        assertThat(vaultApi.delete(token, VAULT).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Integer rows = jdbcTemplate.queryForObject(
                "select count(*) from secrets where vault_id = ?", Integer.class, TestUsers.TRASH_VAULT_ID);
        assertThat(rows).isZero();
    }
}