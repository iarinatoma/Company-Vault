package com.example.template.integration.support;

import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/**
 * HTTP-level access to the vault endpoints with bearer authentication.
 */
public class VaultApiClient {

    private final TestRestTemplate restTemplate;

    public VaultApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> list(@Nullable String accessToken) {
        return exchange(HttpMethod.GET, "/api/v1/vaults", accessToken, null);
    }

    public ResponseEntity<JsonNode> get(@Nullable String accessToken, String id) {
        return exchange(HttpMethod.GET, "/api/v1/vaults/" + id, accessToken, null);
    }

    public ResponseEntity<JsonNode> create(
            @Nullable String accessToken, String name, @Nullable String description, String ownerId) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("name", name);
        body.put("description", description);
        body.put("ownerId", ownerId);
        return exchange(HttpMethod.POST, "/api/v1/vaults", accessToken, body);
    }

    public ResponseEntity<JsonNode> createProject(
            @Nullable String accessToken, String name, @Nullable String ownerId) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("name", name);
        body.put("ownerId", ownerId);
        return exchange(HttpMethod.POST, "/api/v1/vaults/projects", accessToken, body);
    }

    public ResponseEntity<JsonNode> members(@Nullable String accessToken, String vaultId) {
        return exchange(HttpMethod.GET, "/api/v1/vaults/" + vaultId + "/members", accessToken, null);
    }

    public ResponseEntity<JsonNode> addMember(
            @Nullable String accessToken, String vaultId, String email, String accessLevel) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("email", email);
        body.put("accessLevel", accessLevel);
        return exchange(HttpMethod.POST, "/api/v1/vaults/" + vaultId + "/members", accessToken, body);
    }

    /** Adds a member whose access ends at {@code expiresAt} (ISO-8601, e.g. "2026-12-15T10:00:00Z"). */
    public ResponseEntity<JsonNode> addMemberUntil(
            @Nullable String accessToken, String vaultId, String email, String accessLevel, String expiresAt) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("email", email);
        body.put("accessLevel", accessLevel);
        body.put("expiresAt", expiresAt);
        return exchange(HttpMethod.POST, "/api/v1/vaults/" + vaultId + "/members", accessToken, body);
    }

    public ResponseEntity<JsonNode> updateMember(
            @Nullable String accessToken,
            String vaultId,
            String userId,
            String accessLevel,
            @Nullable String expiresAt) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("accessLevel", accessLevel);
        body.put("expiresAt", expiresAt);
        return exchange(HttpMethod.PUT, "/api/v1/vaults/" + vaultId + "/members/" + userId, accessToken, body);
    }

    public ResponseEntity<JsonNode> setGroupLevelUntil(
            @Nullable String accessToken, String vaultId, String groupId, String accessLevel, String expiresAt) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("accessLevel", accessLevel);
        body.put("expiresAt", expiresAt);
        return exchange(HttpMethod.PUT, "/api/v1/vaults/" + vaultId + "/members/groups/" + groupId, accessToken, body);
    }

    public ResponseEntity<JsonNode> removeMember(@Nullable String accessToken, String vaultId, String userId) {
        return exchange(HttpMethod.DELETE, "/api/v1/vaults/" + vaultId + "/members/" + userId, accessToken, null);
    }

    public ResponseEntity<JsonNode> archive(@Nullable String accessToken, String id) {
        return exchange(HttpMethod.PUT, "/api/v1/vaults/" + id + "/archive", accessToken, null);
    }

    public ResponseEntity<JsonNode> delete(@Nullable String accessToken, String id) {
        return exchange(HttpMethod.DELETE, "/api/v1/vaults/" + id, accessToken, null);
    }

    public ResponseEntity<JsonNode> createFolder(@Nullable String accessToken, String vaultId, String name) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("name", name);
        return exchange(HttpMethod.POST, "/api/v1/vaults/" + vaultId + "/folders", accessToken, body);
    }

    public ResponseEntity<JsonNode> createSecret(
            @Nullable String accessToken, String vaultId, String name, String value) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("name", name);
        body.put("value", value);
        return exchange(HttpMethod.POST, "/api/v1/vaults/" + vaultId + "/secrets", accessToken, body);
    }

    public ResponseEntity<JsonNode> groups(@Nullable String accessToken, String vaultId) {
        return exchange(HttpMethod.GET, "/api/v1/vaults/" + vaultId + "/members/groups", accessToken, null);
    }

    public ResponseEntity<JsonNode> setGroupLevel(
            @Nullable String accessToken, String vaultId, String groupId, String accessLevel) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("accessLevel", accessLevel);
        return exchange(HttpMethod.PUT, "/api/v1/vaults/" + vaultId + "/members/groups/" + groupId, accessToken, body);
    }

    public ResponseEntity<JsonNode> removeGroup(@Nullable String accessToken, String vaultId, String groupId) {
        return exchange(HttpMethod.DELETE, "/api/v1/vaults/" + vaultId + "/members/groups/" + groupId, accessToken, null);
    }

    public ResponseEntity<JsonNode> folderMembers(@Nullable String accessToken, String vaultId, String folderId) {
        return exchange(HttpMethod.GET, folderMembersPath(vaultId, folderId), accessToken, null);
    }

    public ResponseEntity<JsonNode> addFolderMember(
            @Nullable String accessToken, String vaultId, String folderId, String email, String accessLevel) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("email", email);
        body.put("accessLevel", accessLevel);
        return exchange(HttpMethod.POST, folderMembersPath(vaultId, folderId), accessToken, body);
    }

    private static String folderMembersPath(String vaultId, String folderId) {
        return "/api/v1/vaults/" + vaultId + "/folders/" + folderId + "/members";
    }

    public ResponseEntity<JsonNode> folders(@Nullable String accessToken, String vaultId) {
        return exchange(HttpMethod.GET, "/api/v1/vaults/" + vaultId + "/folders", accessToken, null);
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, @Nullable String accessToken, @Nullable Map<String, @Nullable Object> body) {
        var headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }
}