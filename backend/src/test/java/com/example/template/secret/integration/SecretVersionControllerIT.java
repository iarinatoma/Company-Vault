package com.example.template.secret.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.SecretTrashApiClient;
import com.example.template.integration.support.SecretVersionApiClient;
import com.example.template.integration.support.TestUsers;
import com.github.database.rider.core.api.dataset.DataSet;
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
@DataSet("datasets/secret-versions.yml")
@DisplayName("Secret version history API")
class SecretVersionControllerIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.VERSIONS_VAULT_ID.toString();

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AuthApiClient authApi;
    private SecretApiClient secretApi;
    private SecretVersionApiClient versionApi;
    private SecretTrashApiClient trashApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
        versionApi = new SecretVersionApiClient(restTemplate);
        trashApi = new SecretTrashApiClient(restTemplate);
    }

    private String editor() {
        return authApi.accessTokenFor(TestUsers.VERSIONS_EDITOR_EMAIL, TestUsers.PASSWORD);
    }

    private String reader() {
        return authApi.accessTokenFor(TestUsers.VERSIONS_READER_EMAIL, TestUsers.PASSWORD);
    }

    /** Creates "Mail" with pass-1, then saves pass-2 and pass-3: two earlier versions. */
    private String secretWithHistory(String token) {
        var created = secretApi.create(token, VAULT, "Mail", "pass-1");
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = bodyOf(created).get("id").asString();
        assertThat(secretApi.update(token, VAULT, id, "Mail", "pass-2").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secretApi.update(token, VAULT, id, "Mail", "pass-3").getStatusCode()).isEqualTo(HttpStatus.OK);
        return id;
    }

    private JsonNode versionsOf(String token, String secretId) {
        var response = versionApi.list(token, VAULT, secretId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return bodyOf(response);
    }

    private static List<Integer> numbersOf(JsonNode versions) {
        var numbers = new ArrayList<Integer>();
        versions.forEach(version -> numbers.add(version.get("versionNumber").asInt()));
        return numbers;
    }

    private String revealedValue(String token, String secretId, String versionId) {
        var response = versionApi.reveal(token, VAULT, secretId, versionId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return bodyOf(response).get("value").asString();
    }

    @Test
    @DisplayName("every edit keeps the previous version: newest first, with who saved it, never the value")
    void edits_keepThePreviousVersions() {
        String token = editor();
        String id = secretWithHistory(token);

        JsonNode versions = versionsOf(token, id);

        assertThat(numbersOf(versions)).containsExactly(2, 1);
        JsonNode newest = versions.get(0);
        assertThat(newest.get("name").asString()).isEqualTo("Mail");
        assertThat(newest.get("changedByEmail").asString()).isEqualTo(TestUsers.VERSIONS_EDITOR_EMAIL);
        assertThat(newest.has("value")).isFalse();
        assertThat(newest.has("encryptedValue")).isFalse();
        assertThat(revealedValue(token, id, versions.get(1).get("id").asString())).isEqualTo("pass-1");
        assertThat(revealedValue(token, id, newest.get("id").asString())).isEqualTo("pass-2");
    }

    @Test
    @DisplayName("saving without any change keeps no version")
    void saveWithoutChange_keepsNoVersion() {
        String token = editor();
        String id = bodyOf(secretApi.create(token, VAULT, "Wi-Fi", "office-wifi")).get("id").asString();

        assertThat(secretApi.update(token, VAULT, id, "Wi-Fi", "office-wifi").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        assertThat(versionsOf(token, id).size()).isZero();
    }

    @Test
    @DisplayName("restoring brings the old value back and keeps the current one as the newest version")
    void restore_bringsTheOldValueBack() {
        String token = editor();
        String id = secretWithHistory(token);
        String oldest = versionsOf(token, id).get(1).get("id").asString();

        assertThat(versionApi.restore(token, VAULT, id, oldest).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(bodyOf(secretApi.reveal(token, VAULT, id)).get("value").asString()).isEqualTo("pass-1");
        JsonNode versions = versionsOf(token, id);
        assertThat(numbersOf(versions)).containsExactly(3, 2, 1);
        assertThat(revealedValue(token, id, versions.get(0).get("id").asString())).isEqualTo("pass-3");
    }

    @Test
    @DisplayName("a reader can open old versions but cannot restore them")
    void reader_canLookButNotRestore() {
        String id = secretWithHistory(editor());
        String token = reader();
        String oldest = versionsOf(token, id).get(1).get("id").asString();

        assertThat(revealedValue(token, id, oldest)).isEqualTo("pass-1");
        var restore = versionApi.restore(token, VAULT, id, oldest);
        assertThat(restore.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(bodyOf(secretApi.reveal(token, VAULT, id)).get("value").asString()).isEqualTo("pass-3");
    }

    @Test
    @DisplayName("an unknown version is not found, and there is no history without a token")
    void unknownVersion_andNoToken() {
        String token = editor();
        String id = secretWithHistory(token);

        var unknown = versionApi.reveal(token, VAULT, id, UUID.randomUUID().toString());
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(bodyOf(unknown).get("code").asString()).isEqualTo("SECRET_VERSION_NOT_FOUND");
        assertThat(versionApi.list(null, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("nothing can be restored in an archived vault, but the history stays readable")
    void archivedVault_isReadOnly() {
        String token = editor();
        String id = secretWithHistory(token);
        String oldest = versionsOf(token, id).get(1).get("id").asString();
        jdbcTemplate.update("update vaults set archived = true where id = ?", TestUsers.VERSIONS_VAULT_ID);

        assertThat(numbersOf(versionsOf(token, id))).containsExactly(2, 1);
        var restore = versionApi.restore(token, VAULT, id, oldest);
        assertThat(restore.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(restore).get("code").asString()).isEqualTo("VAULT_ARCHIVED");
    }

    @Test
    @DisplayName("the history of a secret in the trash is out of reach and comes back with the secret")
    void trash_hidesTheHistoryUntilRestored() {
        String token = editor();
        String id = secretWithHistory(token);
        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(versionApi.list(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(numbersOf(versionsOf(token, id))).containsExactly(2, 1);
    }

    @Test
    @DisplayName("viewing and restoring a version, restoring from the trash and purging are all audited")
    void historyAndTrash_areAudited() {
        String token = editor();
        String id = secretWithHistory(token);
        String oldest = versionsOf(token, id).get(1).get("id").asString();

        revealedValue(token, id, oldest);
        assertThat(versionApi.restore(token, VAULT, id, oldest).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trashApi.restore(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(trashApi.deleteForGood(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        var details = jdbcTemplate.queryForList(
                "select details from audit_events where target_id = ?", String.class, UUID.fromString(id));
        assertThat(details)
                .contains(
                        "version 1 viewed",
                        "restored version 1",
                        "secret restored from the trash",
                        "secret deleted for good from the trash");
    }

    @Test
    @DisplayName("deleting a secret for good deletes its history too")
    void deleteForGood_deletesTheHistory() {
        String token = editor();
        String id = secretWithHistory(token);
        assertThat(secretApi.delete(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(trashApi.deleteForGood(token, VAULT, id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Integer rows = jdbcTemplate.queryForObject(
                "select count(*) from secret_versions where secret_id = ?", Integer.class, UUID.fromString(id));
        assertThat(rows).isZero();
    }
}