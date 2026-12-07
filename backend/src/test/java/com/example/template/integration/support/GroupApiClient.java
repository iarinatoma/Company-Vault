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
 * HTTP-level access to the group endpoints with bearer authentication.
 */
public class GroupApiClient {

    private final TestRestTemplate restTemplate;

    public GroupApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> list(@Nullable String accessToken) {
        return exchange(HttpMethod.GET, "/api/v1/groups", accessToken, null);
    }

    public ResponseEntity<JsonNode> get(@Nullable String accessToken, String groupId) {
        return exchange(HttpMethod.GET, "/api/v1/groups/" + groupId, accessToken, null);
    }

    public ResponseEntity<JsonNode> create(@Nullable String accessToken, String name, @Nullable String description) {
        return exchange(HttpMethod.POST, "/api/v1/groups", accessToken, groupBody(name, description));
    }

    public ResponseEntity<JsonNode> update(
            @Nullable String accessToken, String groupId, String name, @Nullable String description) {
        return exchange(HttpMethod.PUT, "/api/v1/groups/" + groupId, accessToken, groupBody(name, description));
    }

    public ResponseEntity<JsonNode> delete(@Nullable String accessToken, String groupId) {
        return exchange(HttpMethod.DELETE, "/api/v1/groups/" + groupId, accessToken, null);
    }

    public ResponseEntity<JsonNode> members(@Nullable String accessToken, String groupId) {
        return exchange(HttpMethod.GET, "/api/v1/groups/" + groupId + "/members", accessToken, null);
    }

    public ResponseEntity<JsonNode> addMember(@Nullable String accessToken, String groupId, String userId) {
        return exchange(
                HttpMethod.POST, "/api/v1/groups/" + groupId + "/members", accessToken, Map.of("userId", userId));
    }

    public ResponseEntity<JsonNode> removeMember(@Nullable String accessToken, String groupId, String userId) {
        return exchange(HttpMethod.DELETE, "/api/v1/groups/" + groupId + "/members/" + userId, accessToken, null);
    }

    private static Map<String, String> groupBody(String name, @Nullable String description) {
        var body = new HashMap<String, String>();
        body.put("name", name);
        if (description != null) {
            body.put("description", description);
        }
        return body;
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, @Nullable String accessToken, @Nullable Map<String, String> body) {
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