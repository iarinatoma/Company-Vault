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
 * HTTP-level access to the access-request endpoints with bearer authentication.
 */
public class AccessRequestApiClient {

    private static final String BASE = "/api/v1/access-requests";

    private final TestRestTemplate restTemplate;

    public AccessRequestApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> mine(@Nullable String accessToken) {
        return exchange(HttpMethod.GET, BASE + "/mine", accessToken, null);
    }

    public ResponseEntity<JsonNode> create(
            @Nullable String accessToken,
            String resourceType,
            String resourceId,
            String accessLevel,
            @Nullable String reason,
            @Nullable String until) {
        var body = new HashMap<String, @Nullable Object>();
        body.put("resourceType", resourceType);
        body.put("resourceId", resourceId);
        body.put("accessLevel", accessLevel);
        body.put("reason", reason);
        body.put("until", until);
        return exchange(HttpMethod.POST, BASE, accessToken, body);
    }

    public ResponseEntity<JsonNode> withdraw(@Nullable String accessToken, String requestId) {
        return exchange(HttpMethod.POST, BASE + "/" + requestId + "/withdraw", accessToken, null);
    }

    public ResponseEntity<JsonNode> pending(@Nullable String accessToken, String vaultId) {
        return exchange(HttpMethod.GET, BASE + "/vaults/" + vaultId, accessToken, null);
    }

    public ResponseEntity<JsonNode> approve(@Nullable String accessToken, String requestId) {
        return exchange(HttpMethod.POST, BASE + "/" + requestId + "/approve", accessToken, null);
    }

    public ResponseEntity<JsonNode> deny(@Nullable String accessToken, String requestId) {
        return exchange(HttpMethod.POST, BASE + "/" + requestId + "/deny", accessToken, null);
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
