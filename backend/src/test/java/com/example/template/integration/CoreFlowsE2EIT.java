package com.example.template.integration;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.ShareLinkApiClient;
import com.example.template.integration.support.TestUsers;
import com.example.template.integration.support.VaultApiClient;
import com.github.database.rider.core.api.dataset.DataSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

@DataSet("datasets/vaults.yml")
class CoreFlowsE2EIT extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    private AuthApiClient authApi;
    private VaultApiClient vaultApi;
    private SecretApiClient secretApi;
    private ShareLinkApiClient shareLinkApi;

    @BeforeEach
    void setUpClients() {
        this.authApi = new AuthApiClient(restTemplate);
        this.vaultApi = new VaultApiClient(restTemplate);
        this.secretApi = new SecretApiClient(restTemplate);
        this.shareLinkApi = new ShareLinkApiClient(restTemplate);
    }

    @Test
    @DisplayName("E2E: Login -> Vault -> Secret -> Reveal -> Foreign denied -> One-time ShareLink")
    void coreFlowsWorkEndToEnd() {
        // 1. Login as Owner (Admin from datasets/vaults.yml) and Outsider
        String ownerToken = authApi.accessTokenFor(TestUsers.VAULTS_ADMIN_EMAIL, TestUsers.PASSWORD);
        String otherToken = authApi.accessTokenFor(TestUsers.VAULTS_OUTSIDER_EMAIL, TestUsers.PASSWORD);

        assertThat(ownerToken).isNotBlank();
        assertThat(otherToken).isNotBlank();

        // 2. Create Vault
        ResponseEntity<JsonNode> vaultResponse = vaultApi.create(
                ownerToken,
                "E2E Test Vault",
                "Created by E2E test",
                TestUsers.VAULTS_ADMIN_ID.toString());
        assertThat(vaultResponse.getStatusCode()).isIn(HttpStatus.OK, HttpStatus.CREATED);
        String vaultId = requireNonNull(vaultResponse.getBody()).get("id").asText();
        assertThat(vaultId).isNotBlank();

        // 3. Create Secret
        String secretName = "E2E API Key";
        String secretValue = "super-secret-e2e-value-123";
        ResponseEntity<JsonNode> secretResponse = secretApi.create(ownerToken, vaultId, secretName, secretValue);
        assertThat(secretResponse.getStatusCode()).isIn(HttpStatus.OK, HttpStatus.CREATED);
        String secretId = requireNonNull(secretResponse.getBody()).get("id").asText();
        assertThat(secretId).isNotBlank();

        // 4. View / Copy Secret (reveal) as Owner
        ResponseEntity<JsonNode> revealResponse = secretApi.reveal(ownerToken, vaultId, secretId);
        assertThat(revealResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(requireNonNull(revealResponse.getBody()).get("value").asText()).isEqualTo(secretValue);

        // 5. Foreign Secret -> Denied
        ResponseEntity<JsonNode> foreignReveal = secretApi.reveal(otherToken, vaultId, secretId);
        assertThat(foreignReveal.getStatusCode()).isIn(HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND);

        // 6. One-time Share Link -> Create (60 min expiry, maxViews = 1) -> Redeem (OK) -> Redeem again (Denied)
        ResponseEntity<JsonNode> linkResponse = shareLinkApi.create(ownerToken, vaultId, secretId, 60, 1);
        assertThat(linkResponse.getStatusCode()).isIn(HttpStatus.OK, HttpStatus.CREATED);
        String linkToken = requireNonNull(linkResponse.getBody()).get("token").asText();
        assertThat(linkToken).isNotBlank();

        // First redeem (public, no auth token needed)
        ResponseEntity<JsonNode> redeemFirst = shareLinkApi.redeem(linkToken);
        assertThat(redeemFirst.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(requireNonNull(redeemFirst.getBody()).get("value").asText()).isEqualTo(secretValue);

        // Second redeem must be rejected (one-time link)
        ResponseEntity<JsonNode> redeemSecond = shareLinkApi.redeem(linkToken);
        assertThat(redeemSecond.getStatusCode())
                .isIn(HttpStatus.GONE, HttpStatus.NOT_FOUND, HttpStatus.BAD_REQUEST, HttpStatus.CONFLICT);
    }
}