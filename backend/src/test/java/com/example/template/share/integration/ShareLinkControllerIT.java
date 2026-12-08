package com.example.template.share.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.ShareLinkApiClient;
import com.example.template.integration.support.TestUsers;
import com.github.database.rider.core.api.dataset.DataSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * No {@code @Nested} groups here on purpose: database-rider resolves {@code @DataSet} via
 * {@code Class#getAnnotation}, which never sees the annotation of an enclosing class.
 */
@DataSet("datasets/share-links.yml")
@DisplayName("Share link API")
class ShareLinkControllerIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.SHARE_VAULT_ID.toString();

    private AuthApiClient authApi;
    private SecretApiClient secretApi;
    private ShareLinkApiClient shareApi;

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
        shareApi = new ShareLinkApiClient(restTemplate);
    }

    private String managerToken() {
        return authApi.accessTokenFor(TestUsers.SHARE_MANAGER_EMAIL, TestUsers.PASSWORD);
    }

    private String createSecret(String token, String value) {
        var created = secretApi.create(token, VAULT, "Wi-Fi Office", value);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return bodyOf(created).get("id").asString();
    }

    @Test
    @DisplayName("anyone with the link opens it without an account — exactly as often as allowed")
    void redeem_withoutAccount_untilViewsAreUsed() {
        String token = managerToken();
        String secretId = createSecret(token, "office-wifi-2026");

        var created = shareApi.create(token, VAULT, secretId, 60, 1);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String linkToken = bodyOf(created).get("token").asString();

        var opened = shareApi.redeem(linkToken);
        assertThat(opened.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(opened).get("value").asString()).isEqualTo("office-wifi-2026");
        assertThat(bodyOf(opened).get("name").asString()).isEqualTo("Wi-Fi Office");
        assertThat(bodyOf(opened).get("remainingViews").asInt()).isZero();

        var again = shareApi.redeem(linkToken);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(bodyOf(again).get("code").asString()).isEqualTo("SHARE_LINK_INVALID");
    }

    @Test
    @DisplayName("only MANAGE may share: a reader gets 403, an outsider cannot even list the links")
    void create_withoutManage_isForbidden() {
        String secretId = createSecret(managerToken(), "s3cr3t");
        String readerToken = authApi.accessTokenFor(TestUsers.SHARE_READER_EMAIL, TestUsers.PASSWORD);
        String outsiderToken = authApi.accessTokenFor(TestUsers.SHARE_OUTSIDER_EMAIL, TestUsers.PASSWORD);

        assertThat(shareApi.create(readerToken, VAULT, secretId, 60, 1).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(shareApi.list(outsiderToken, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(shareApi.create(null, VAULT, secretId, 60, 1).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("the list never shows tokens, and a revoked link stops working at once")
    void listAndRevoke() {
        String token = managerToken();
        String secretId = createSecret(token, "s3cr3t");
        var created = shareApi.create(token, VAULT, secretId, 60, 5);
        String linkId = bodyOf(created).get("id").asString();
        String linkToken = bodyOf(created).get("token").asString();

        var links = shareApi.list(token, VAULT, secretId);
        assertThat(links.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bodyOf(links).size()).isEqualTo(1);
        assertThat(bodyOf(links).get(0).get("active").asBoolean()).isTrue();
        assertThat(bodyOf(links).get(0).has("token")).isFalse();

        assertThat(shareApi.revoke(token, VAULT, secretId, linkId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(shareApi.redeem(linkToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("deleting the secret also deletes its links")
    void deleteSecret_invalidatesLinks() {
        String token = managerToken();
        String secretId = createSecret(token, "s3cr3t");
        String linkToken = bodyOf(shareApi.create(token, VAULT, secretId, 60, 5)).get("token").asString();

        assertThat(secretApi.delete(token, VAULT, secretId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(shareApi.redeem(linkToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("an unknown token answers 404, and limits outside 5 min–7 days or 1–10 views answer 400")
    void unknownTokenAndInvalidLimits() {
        String token = managerToken();
        String secretId = createSecret(token, "s3cr3t");

        var unknown = shareApi.redeem("this-token-does-not-exist");
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(bodyOf(unknown).get("code").asString()).isEqualTo("SHARE_LINK_INVALID");

        assertThat(shareApi.create(token, VAULT, secretId, 60, 11).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(shareApi.create(token, VAULT, secretId, 1, 1).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}