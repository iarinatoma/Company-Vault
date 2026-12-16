package com.example.template.integration.support;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/** HTTP-level access to the version history of a secret. */
public class SecretVersionApiClient {

    private final TestRestTemplate restTemplate;

    public SecretVersionApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> list(@Nullable String accessToken, String vaultId, String secretId) {
        return exchange(HttpMethod.GET, base(vaultId, secretId), accessToken);
    }

    public ResponseEntity<JsonNode> reveal(
            @Nullable String accessToken, String vaultId, String secretId, String versionId) {
        return exchange(HttpMethod.GET, base(vaultId, secretId) + "/" + versionId + "/value", accessToken);
    }

    public ResponseEntity<JsonNode> restore(
            @Nullable String accessToken, String vaultId, String secretId, String versionId) {
        return exchange(HttpMethod.POST, base(vaultId, secretId) + "/" + versionId + "/restore", accessToken);
    }

    private static String base(String vaultId, String secretId) {
        return "/api/v1/vaults/" + vaultId + "/secrets/" + secretId + "/versions";
    }

    private ResponseEntity<JsonNode> exchange(HttpMethod method, String path, @Nullable String accessToken) {
        var headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(headers), JsonNode.class);
    }
}