package com.example.template.integration.support;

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
 * HTTP-level access to the share-link endpoints; redeem is public and needs no token.
 */
public class ShareLinkApiClient {

    private final TestRestTemplate restTemplate;

    public ShareLinkApiClient(TestRestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public ResponseEntity<JsonNode> create(
            @Nullable String accessToken, String vaultId, String secretId, int expiresInMinutes, int maxViews) {
        return exchange(
                HttpMethod.POST,
                base(vaultId, secretId),
                accessToken,
                Map.of("expiresInMinutes", expiresInMinutes, "maxViews", maxViews));
    }

    public ResponseEntity<JsonNode> list(@Nullable String accessToken, String vaultId, String secretId) {
        return exchange(HttpMethod.GET, base(vaultId, secretId), accessToken, null);
    }

    public ResponseEntity<JsonNode> revoke(@Nullable String accessToken, String vaultId, String secretId, String linkId) {
        return exchange(HttpMethod.DELETE, base(vaultId, secretId) + "/" + linkId, accessToken, null);
    }

    public ResponseEntity<JsonNode> redeem(String linkToken) {
        return exchange(HttpMethod.POST, "/api/v1/share-links/redeem", null, Map.of("token", linkToken));
    }

    private static String base(String vaultId, String secretId) {
        return "/api/v1/vaults/" + vaultId + "/secrets/" + secretId + "/share-links";
    }

    private ResponseEntity<JsonNode> exchange(
            HttpMethod method, String path, @Nullable String accessToken, @Nullable Map<String, ?> body) {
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