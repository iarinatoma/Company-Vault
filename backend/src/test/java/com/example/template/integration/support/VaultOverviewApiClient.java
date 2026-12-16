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
        var headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return restTemplate.exchange("/api/v1/admin/vaults", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }
}