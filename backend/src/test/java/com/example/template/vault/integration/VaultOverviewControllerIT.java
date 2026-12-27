package com.example.template.vault.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultOverviewApiClient;
import com.github.database.rider.core.api.dataset.DataSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * No {@code @Nested} groups here on purpose: database-rider resolves {@code @DataSet} via
 * {@code Class#getAnnotation}, which never sees the annotation of an enclosing class.
 */
@DataSet("datasets/vault-overview.yml")
@DisplayName("Vault overview API (administrators)")
class VaultOverviewControllerIT extends AbstractIntegrationTest {

    private static final String PROJECT = TestUsers.OVERVIEW_PROJECT_VAULT_ID.toString();

    private AuthApiClient authApi;
    private SecretApiClient secretApi;
    private VaultOverviewApiClient overviewApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
        overviewApi = new VaultOverviewApiClient(restTemplate);
    }

    private String tokenOf(String email) {
        return authApi.accessTokenFor(email, TestUsers.PASSWORD);
    }

    /** The owner creates three secrets in the project vault and moves one of them to the trash. */
    private void twoLiveSecretsAndOneInTheTrash() {
        String owner = tokenOf(TestUsers.OVERVIEW_OWNER_EMAIL);
        secretApi.create(owner, PROJECT, "Database", "db-pass-1");
        secretApi.create(owner, PROJECT, "Mail", "mail-pass-1");
        String trashed = bodyOf(secretApi.create(owner, PROJECT, "Old token", "old-token-1")).get("id").asString();
        assertThat(secretApi.delete(owner, PROJECT, trashed).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    @DisplayName("an administrator sees every vault with owners, members, groups and live secrets — never values")
    void admin_seesEveryVault() {
        twoLiveSecretsAndOneInTheTrash();

        var response = overviewApi.overview(tokenOf(TestUsers.OVERVIEW_ADMIN_EMAIL));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode overview = bodyOf(response);
        assertThat(overview.size()).isEqualTo(2);

        JsonNode archive = overview.get(0);
        assertThat(archive.get("name").asString()).isEqualTo("Overview Archive");
        assertThat(archive.get("archived").asBoolean()).isTrue();
        assertThat(archive.get("ownerEmails").get(0).asString()).isEqualTo(TestUsers.OVERVIEW_OWNER_EMAIL);
        assertThat(archive.get("memberCount").asInt()).isEqualTo(1);
        assertThat(archive.get("secretCount").asLong()).isZero();

        JsonNode project = overview.get(1);
        assertThat(project.get("name").asString()).isEqualTo("Overview Project");
        assertThat(project.get("type").asString()).isEqualTo("PROJECT");
        assertThat(project.get("ownerEmails").size()).isEqualTo(1);
        assertThat(project.get("ownerEmails").get(0).asString()).isEqualTo(TestUsers.OVERVIEW_OWNER_EMAIL);
        // owner and reader directly, colleague through the group; the auditor in the group never counts
        assertThat(project.get("memberCount").asInt()).isEqualTo(3);
        assertThat(project.get("groupCount").asInt()).isEqualTo(1);
        assertThat(project.get("secretCount").asLong()).as("the trashed secret is not counted").isEqualTo(2);
        assertThat(project.get("createdByEmail").asString()).isEqualTo(TestUsers.OVERVIEW_ADMIN_EMAIL);

        assertThat(overview.toString()).doesNotContain("db-pass-1", "mail-pass-1", "encryptedValue");
    }

    @Test
    @DisplayName("personal vaults are not listed, only counted, and only for administrators")
    void personalVaults_areOnlyCounted() {
        String admin = tokenOf(TestUsers.OVERVIEW_ADMIN_EMAIL);

        assertThat(bodyOf(overviewApi.overview(admin)).toString()).doesNotContain("Overview Personal");
        var count = overviewApi.personalCount(admin);
        assertThat(count.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(count).get("count").asLong()).isEqualTo(1);
        assertThat(overviewApi.personalCount(tokenOf(TestUsers.OVERVIEW_OWNER_EMAIL)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("the overview opens no vault: the administrator still cannot list its secrets")
    void admin_getsNoAccessToSecrets() {
        twoLiveSecretsAndOneInTheTrash();
        String admin = tokenOf(TestUsers.OVERVIEW_ADMIN_EMAIL);

        assertThat(overviewApi.overview(admin).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(secretApi.list(admin, PROJECT).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("project owners and auditors get no overview, and nobody without a token")
    void othersAreRejected() {
        assertThat(overviewApi.overview(tokenOf(TestUsers.OVERVIEW_OWNER_EMAIL)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(overviewApi.overview(tokenOf(TestUsers.OVERVIEW_AUDITOR_EMAIL)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(overviewApi.overview(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}