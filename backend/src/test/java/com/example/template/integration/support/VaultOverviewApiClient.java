package com.example.template.integration.support;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/** HTTP-level access to the administrators' overview of all vaults. */
public class VaultOverviewApiClient {

    private final TestRestTemplate restTemplate;

    public VaultOverviewApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> overview(@Nullable String accessToken) {
        return get("/api/v1/admin/vaults", accessToken);
    }

    public ResponseEntity<JsonNode> personalCount(@Nullable String accessToken) {
        return get("/api/v1/admin/vaults/personal-count", accessToken);
    }

    private ResponseEntity<JsonNode> get(String url, @Nullable String accessToken) {
        var headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }
}