package com.example.template.integration.support;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/** HTTP-level access to the trash of a vault. */
public class SecretTrashApiClient {

    private final TestRestTemplate restTemplate;

    public SecretTrashApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> list(@Nullable String accessToken, String vaultId) {
        return exchange(HttpMethod.GET, base(vaultId), accessToken);
    }

    public ResponseEntity<JsonNode> restore(@Nullable String accessToken, String vaultId, String secretId) {
        return exchange(HttpMethod.POST, base(vaultId) + "/" + secretId + "/restore", accessToken);
    }

    public ResponseEntity<JsonNode> deleteForGood(@Nullable String accessToken, String vaultId, String secretId) {
        return exchange(HttpMethod.DELETE, base(vaultId) + "/" + secretId, accessToken);
    }

    private static String base(String vaultId) {
        return "/api/v1/vaults/" + vaultId + "/trash";
    }

    private ResponseEntity<JsonNode> exchange(HttpMethod method, String path, @Nullable String accessToken) {
        var headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(headers), JsonNode.class);
    }
}