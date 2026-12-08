package com.example.template.vault.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.access.repository.AccessGrantRepository;
import com.example.template.access.service.AccessGrantExpiry;
import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.GroupApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.example.template.shared.security.ResourceType;
import com.github.database.rider.core.api.dataset.DataSet;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

/** Time-limited access (spec 4.4, e.g. a contractor for 7 days), end to end through the API. */
@DataSet("datasets/vault-members.yml")
@DisplayName("Time-limited access")
class AccessExpiryIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.MEMBERS_VAULT_ID.toString();

    @Autowired
    private AccessGrantRepository accessGrantRepository;

    @Autowired
    private AccessGrantExpiry accessGrantExpiry;

    private AuthApiClient authApi;
    private VaultApiClient vaultApi;
    private GroupApiClient groupApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        vaultApi = new VaultApiClient(restTemplate);
        groupApi = new GroupApiClient(restTemplate);
    }

    private String tokenFor(String email) {
        return authApi.accessTokenFor(email, TestUsers.PASSWORD);
    }

    private static String inSevenDays() {
        return Instant.now().plus(Duration.ofDays(7)).toString();
    }

    /** Moves a stored grant's time limit into the past, as if the seven days were over. */
    private void letExpire(UUID userId, ResourceType type, UUID resourceId) {
        var grant = accessGrantRepository
                .findByUserIdAndResourceTypeAndResourceId(userId, type, resourceId)
                .orElseThrow();
        grant.setExpiresAt(Instant.now().minus(Duration.ofMinutes(1)));
        accessGrantRepository.save(grant);
    }

    /** The member list row of one e-mail. */
    private static tools.jackson.databind.JsonNode rowOf(tools.jackson.databind.JsonNode members, String email) {
        for (int i = 0; i < members.size(); i++) {
            if (email.equals(members.get(i).get("email").asString())) {
                return members.get(i);
            }
        }
        throw new AssertionError("no member " + email);
    }

    @Test
    @DisplayName("a contractor added for 7 days sees the vault, and loses it as soon as the time is up")
    void temporaryMember_losesAccessWhenExpired() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);

        var added = vaultApi.addMemberUntil(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ", inSevenDays());

        assertThat(added.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(added).get("expiresAt").isNull()).isFalse();
        assertThat(vaultApi.get(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        letExpire(TestUsers.MEMBERS_COLLEAGUE_ID, ResourceType.VAULT, TestUsers.MEMBERS_VAULT_ID);

        assertThat(vaultApi.get(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(bodyOf(vaultApi.members(manager, VAULT)).size()).isEqualTo(1);
    }

    @Test
    @DisplayName("a reader raised to WRITE for 7 days is a reader again afterwards, not shut out")
    void temporaryUpgrade_fallsBackToRead() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ");

        vaultApi.updateMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), "WRITE", inSevenDays());

        var row = rowOf(bodyOf(vaultApi.members(manager, VAULT)), TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        assertThat(row.get("accessLevel").asString()).isEqualTo("WRITE");
        assertThat(row.get("thenLevel").asString()).isEqualTo("READ");

        letExpire(TestUsers.MEMBERS_COLLEAGUE_ID, ResourceType.VAULT, TestUsers.MEMBERS_VAULT_ID);

        assertThat(bodyOf(vaultApi.get(tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL), VAULT)).get("accessLevel").asString())
                .isEqualTo("READ");
        accessGrantExpiry.removeExpiredGrants();
        var after = rowOf(bodyOf(vaultApi.members(manager, VAULT)), TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        assertThat(after.get("accessLevel").asString()).isEqualTo("READ");
        assertThat(after.get("expiresAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("a time limit in the past is rejected")
    void limitInThePast_returns400() {
        String yesterday = Instant.now().minus(Duration.ofDays(1)).toString();

        var response = vaultApi.addMemberUntil(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL), VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ", yesterday);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("the cleanup job removes an expired vault grant together with the folder grants inside")
    void cleanup_expiredVaultGrant_takesFolderGrantsWithIt() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = bodyOf(vaultApi.createFolder(manager, VAULT, "Staging")).get("id").asString();
        vaultApi.addMemberUntil(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "READ", inSevenDays());
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");
        letExpire(TestUsers.MEMBERS_COLLEAGUE_ID, ResourceType.VAULT, TestUsers.MEMBERS_VAULT_ID);

        accessGrantExpiry.removeExpiredGrants();

        assertThat(accessGrantRepository.findByUserIdAndResourceTypeAndResourceId(
                        TestUsers.MEMBERS_COLLEAGUE_ID, ResourceType.VAULT, TestUsers.MEMBERS_VAULT_ID))
                .isEmpty();
        assertThat(bodyOf(vaultApi.folderMembers(manager, VAULT, folderId)).size()).isEqualTo(0);
    }

    @Test
    @DisplayName("the only manager cannot be given a time limit (409 LAST_MANAGER)")
    void lastManager_withTimeLimit_returns409() {
        var response = vaultApi.updateMember(
                tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL),
                VAULT,
                TestUsers.MEMBERS_MANAGER_ID.toString(),
                "MANAGE",
                inSevenDays());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(bodyOf(response).get("code").asString()).isEqualTo("LAST_MANAGER");
    }

    @Test
    @DisplayName("a group can get time-limited access too, and the group list shows until when")
    void groupWithTimeLimit_showsExpiry() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String groupId = bodyOf(groupApi.create(admin, "Contractors", null)).get("id").asString();

        var response = vaultApi.setGroupLevelUntil(manager, VAULT, groupId, "READ", inSevenDays());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        var groups = bodyOf(vaultApi.groups(manager, VAULT));
        assertThat(groups.size()).isEqualTo(1);
        assertThat(groups.get(0).get("expiresAt").isNull()).isFalse();
    }
}
