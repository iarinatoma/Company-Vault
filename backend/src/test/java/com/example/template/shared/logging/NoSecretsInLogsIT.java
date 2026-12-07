package com.example.template.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.template.integration.AbstractIntegrationTest;
import com.example.template.integration.support.AuthApiClient;
import com.example.template.integration.support.SecretApiClient;
import com.example.template.integration.support.TestUsers;
import com.github.database.rider.core.api.dataset.DataSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

/**
 * Card "Sicherstellen, dass keine Secret-Werte in Logs landen": runs the flows that handle
 * plaintext — login, creating, revealing and changing a secret, generating a password, a
 * malformed request body — with DEBUG logging switched on, and checks that none of the
 * plaintext values shows up in the log output. The actions themselves are still logged, by id.
 */
@DataSet("datasets/no-secrets-in-logs.yml")
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("No secret values in logs")
class NoSecretsInLogsIT extends AbstractIntegrationTest {

    private static final String VAULT = TestUsers.LOGS_VAULT_ID.toString();

    /**
     * Server-side loggers a developer might switch to DEBUG while debugging. Client-side loggers
     * (e.g. the test's own RestTemplate) are left alone: they would print the request bodies
     * this test sends.
     */
    private static final List<String> DEBUG_LOGGERS =
            List.of("com.example.template", "org.springframework.web.servlet", "org.hibernate.SQL");

    @Autowired
    private LoggingSystem loggingSystem;

    private AuthApiClient authApi;
    private SecretApiClient secretApi;

    /** A unique value made of letters and digits only, so a JSON parser would quote it whole. */
    private static String canary() {
        return "canary" + UUID.randomUUID().toString().replace("-", "");
    }

    @BeforeEach
    void setUp() {
        authApi = new AuthApiClient(restTemplate);
        secretApi = new SecretApiClient(restTemplate);
        DEBUG_LOGGERS.forEach(logger -> loggingSystem.setLogLevel(logger, LogLevel.DEBUG));
    }

    @AfterEach
    void resetLogLevels() {
        DEBUG_LOGGERS.forEach(logger -> loggingSystem.setLogLevel(logger, null));
    }

    @Test
    @DisplayName("passwords, secret values and tokens never reach the log, even with DEBUG logging on")
    void plaintextValues_neverReachTheLog(CapturedOutput output) {
        String value = canary();
        String newValue = canary();
        String malformedValue = canary();

        String token = authApi.accessTokenFor(TestUsers.LOGS_USER_EMAIL, TestUsers.PASSWORD);

        var created = secretApi.create(token, VAULT, "Log canary", value);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String secretId = bodyOf(created).get("id").asString();

        var revealed = secretApi.reveal(token, VAULT, secretId);
        assertThat(bodyOf(revealed).get("value").asString()).isEqualTo(value);

        var updated = secretApi.update(token, VAULT, secretId, "Log canary", newValue);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);

        var headers = new HttpHeaders();
        headers.setBearerAuth(token);
        var generated = restTemplate.exchange(
                "/api/v1/password-generator", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
        assertThat(generated.getStatusCode()).isEqualTo(HttpStatus.OK);
        String generatedPassword = bodyOf(generated).get("password").asString();

        // the value is not quoted, so the JSON parser fails — and its message would quote the value
        headers.setContentType(MediaType.APPLICATION_JSON);
        String malformedBody = "{\"name\": \"Broken\", \"value\": " + malformedValue + "}";
        var malformed = restTemplate.exchange(
                "/api/v1/vaults/" + VAULT + "/secrets",
                HttpMethod.POST,
                new HttpEntity<>(malformedBody, headers),
                JsonNode.class);
        assertThat(malformed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(bodyOf(malformed).get("code").asString()).isEqualTo("VALIDATION_FAILED");

        assertThat(output.getAll())
                .contains("Secret " + secretId)
                .doesNotContain(TestUsers.PASSWORD, token, value, newValue, generatedPassword, malformedValue);
    }
}