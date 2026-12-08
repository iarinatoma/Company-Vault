package com.example.template.access.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.access.dto.GrantResourceAccessRequest;
import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.GroupApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.example.template.shared.security.AccessLevel;
import com.github.database.rider.core.api.dataset.DataSet;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/**
 * Integration tests for unified "Who has access?" overview and immediate access revocation
 * across vaults, folders, and secrets.
 */
@DataSet("datasets/vault-members.yml")
@DisplayName("Resource access overview & immediate revocation API")
class ResourceAccessControllerIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.MEMBERS_VAULT_ID.toString();

    private AuthApiClient authApi;
    private VaultApiClient vaultApi;
    private GroupApiClient groupApi;
    private SecretApiClient secretApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        vaultApi = new VaultApiClient(restTemplate);
        groupApi = new GroupApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
    }

    private String tokenFor(String email) {
        return authApi.accessTokenFor(email, TestUsers.PASSWORD);
    }

    private String newFolder(String managerToken, String name) {
        return bodyOf(vaultApi.createFolder(managerToken, VAULT, name)).get("id").asString();
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<JsonNode> getOverview(String token, String resourceType, String resourceId) {
        return restTemplate.exchange(
                "/api/v1/access/{resourceType}/{resourceId}",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                JsonNode.class,
                resourceType,
                resourceId);
    }

    private ResponseEntity<JsonNode> setUserAccess(
            String token, String resourceType, String resourceId, String userId, AccessLevel level) {
        var body = new GrantResourceAccessRequest(level, null);
        return restTemplate.exchange(
                "/api/v1/access/{resourceType}/{resourceId}/users/{userId}",
                HttpMethod.PUT,
                new HttpEntity<>(body, bearerHeaders(token)),
                JsonNode.class,
                resourceType,
                resourceId,
                userId);
    }

    private ResponseEntity<JsonNode> revokeUserAccess(
            String token, String resourceType, String resourceId, String userId, boolean blockInherited) {
        return restTemplate.exchange(
                "/api/v1/access/{resourceType}/{resourceId}/users/{userId}?blockInherited={blockInherited}",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(token)),
                JsonNode.class,
                resourceType,
                resourceId,
                userId,
                blockInherited);
    }

    private ResponseEntity<JsonNode> setGroupAccess(
            String token, String resourceType, String resourceId, String groupId, AccessLevel level) {
        var body = new GrantResourceAccessRequest(level, null);
        return restTemplate.exchange(
                "/api/v1/access/{resourceType}/{resourceId}/groups/{groupId}",
                HttpMethod.PUT,
                new HttpEntity<>(body, bearerHeaders(token)),
                JsonNode.class,
                resourceType,
                resourceId,
                groupId);
    }

    private ResponseEntity<JsonNode> revokeGroupAccess(
            String token, String resourceType, String resourceId, String groupId, boolean blockInherited) {
        return restTemplate.exchange(
                "/api/v1/access/{resourceType}/{resourceId}/groups/{groupId}?blockInherited={blockInherited}",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(token)),
                JsonNode.class,
                resourceType,
                resourceId,
                groupId,
                blockInherited);
    }


    @Test
    @DisplayName("1. GET /api/v1/access/SECRET/{secretId} lists direct, folder-inherited, vault-inherited users and groups")
    void getOverview_secret_returnsDirectInheritedAndGroupAccess() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String folderId = newFolder(manager, "Backend Prod");
        String secretId = bodyOf(secretApi.createIn(manager, VAULT, folderId, "DB Password", "s3cr3t"))
                .get("id")
                .asString();

        // Group on vault
        String groupId = bodyOf(groupApi.create(admin, "DevOps", null)).get("id").asString();
        groupApi.addMember(admin, groupId, TestUsers.MEMBERS_COLLEAGUE_ID.toString());
        vaultApi.setGroupLevel(manager, VAULT, groupId, "READ");

        // Direct user on folder
        vaultApi.addFolderMember(manager, VAULT, folderId, TestUsers.MEMBERS_PO_EMAIL, "WRITE");

        var response = getOverview(manager, "SECRET", secretId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode root = bodyOf(response);

        JsonNode users = root.get("users");
        Map<String, JsonNode> usersByEmail = new HashMap<>();
        for (int i = 0; i < users.size(); i++) {
            usersByEmail.put(users.get(i).get("email").asString(), users.get(i));
        }

        assertThat(usersByEmail).hasSize(3);
        assertThat(usersByEmail.get(TestUsers.MEMBERS_MANAGER_EMAIL).get("level").asString()).isEqualTo("MANAGE");
        assertThat(usersByEmail.get(TestUsers.MEMBERS_MANAGER_EMAIL).get("grantedOnType").asString()).isEqualTo("VAULT");
        assertThat(usersByEmail.get(TestUsers.MEMBERS_PO_EMAIL).get("level").asString()).isEqualTo("WRITE");
        assertThat(usersByEmail.get(TestUsers.MEMBERS_PO_EMAIL).get("grantedOnType").asString()).isEqualTo("FOLDER");
        assertThat(usersByEmail.get(TestUsers.MEMBERS_COLLEAGUE_EMAIL).get("level").asString()).isEqualTo("READ");
        assertThat(usersByEmail.get(TestUsers.MEMBERS_COLLEAGUE_EMAIL).get("viaGroupName").asString()).isEqualTo("DevOps");

        JsonNode groups = root.get("groups");
        assertThat(groups.size()).isEqualTo(1);
        assertThat(groups.get(0).get("name").asString()).isEqualTo("DevOps");
        assertThat(groups.get(0).get("level").asString()).isEqualTo("READ");
        assertThat(groups.get(0).get("directOnResource").asBoolean()).isFalse();
        assertThat(groups.get(0).get("canBlockOverride").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("2. Direct revocation on a secret immediately denies secret access (403 FORBIDDEN)")
    void revokeDirectUserAccess_onSecret_deniesAccessImmediately() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        String secretId = bodyOf(secretApi.create(manager, VAULT, "API Key", "key-123"))
                .get("id")
                .asString();

        assertThat(setUserAccess(manager, "SECRET", secretId, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), AccessLevel.READ)
                .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.reveal(colleague, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Immediately revoke direct grant
        var revoked = revokeUserAccess(manager, "SECRET", secretId, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), false);
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // Next request must fail immediately with 403
        assertThat(secretApi.reveal(colleague, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("3. Revoking inherited access (blockInherited=true) blocks only that secret and records an override")
    void revokeInheritedAccess_withBlockInherited_blocksOnlyTargetSecretAndCanBeRestored() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        vaultApi.addMember(manager, VAULT, TestUsers.MEMBERS_COLLEAGUE_EMAIL, "WRITE");

        String secretBlocked = bodyOf(secretApi.create(manager, VAULT, "Master Root Key", "top-secret"))
                .get("id")
                .asString();
        String secretAllowed = bodyOf(secretApi.create(manager, VAULT, "Staging Key", "normal-secret"))
                .get("id")
                .asString();

        // Without blockInherited=true, revoking an inherited grant returns 400
        assertThat(revokeUserAccess(manager, "SECRET", secretBlocked, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), false)
                .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // With blockInherited=true, creates a NO_ACCESS override on secretBlocked
        var blocked = revokeUserAccess(manager, "SECRET", secretBlocked, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), true);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // Blocked on secretBlocked, still able to read secretAllowed
        assertThat(secretApi.reveal(colleague, VAULT, secretBlocked).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(secretApi.reveal(colleague, VAULT, secretAllowed).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Appears under overrides in overview
        JsonNode overview = bodyOf(getOverview(manager, "SECRET", secretBlocked));
        assertThat(overview.get("overrides").size()).isEqualTo(1);
        assertThat(overview.get("overrides").get(0).get("principalType").asString()).isEqualTo("USER");
        assertThat(overview.get("overrides").get(0).get("label").asString())
                .isEqualTo(TestUsers.MEMBERS_COLLEAGUE_EMAIL);

        // Removing the NO_ACCESS override restores inherited vault access
        var unblocked = revokeUserAccess(
                manager, "SECRET", secretBlocked, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), false);
        assertThat(unblocked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.reveal(colleague, VAULT, secretBlocked).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("4. Revoking a group on a folder immediately revokes members' access to secrets inside it")
    void revokeGroupAccess_onFolder_revokesMembersImmediately() {
        String admin = tokenFor(TestUsers.MEMBERS_ADMIN_EMAIL);
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);

        String folderId = newFolder(manager, "Payments");
        String secretId = bodyOf(secretApi.createIn(manager, VAULT, folderId, "Stripe Live", "sk_live_1"))
                .get("id")
                .asString();

        String groupId = bodyOf(groupApi.create(admin, "Payments Team", null)).get("id").asString();
        groupApi.addMember(admin, groupId, TestUsers.MEMBERS_COLLEAGUE_ID.toString());

        // Grant group access directly on folder
        assertThat(setGroupAccess(manager, "FOLDER", folderId, groupId, AccessLevel.READ).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secretApi.reveal(colleague, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Revoke group via ResourceAccessController
        var revoked = revokeGroupAccess(manager, "FOLDER", folderId, groupId, false);
        assertThat(revoked.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // Member immediately loses access to secrets in that folder
        assertThat(secretApi.reveal(colleague, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("5. A user with only READ or WRITE on a secret gets 403 FORBIDDEN on overview and revocation")
    void unauthorizedUser_withReadOrWrite_gets403() {
        String manager = tokenFor(TestUsers.MEMBERS_MANAGER_EMAIL);
        String colleague = tokenFor(TestUsers.MEMBERS_COLLEAGUE_EMAIL);
        String secretId = bodyOf(secretApi.create(manager, VAULT, "Shared Note", "hello"))
                .get("id")
                .asString();

        setUserAccess(manager, "SECRET", secretId, TestUsers.MEMBERS_COLLEAGUE_ID.toString(), AccessLevel.WRITE);

        assertThat(getOverview(colleague, "SECRET", secretId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(revokeUserAccess(colleague, "SECRET", secretId, TestUsers.MEMBERS_MANAGER_ID.toString(), false)
                .getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }
}