package com.example.template.shared.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.example.template.auth.dto.LoginRequest;
import com.example.template.auth.dto.ResetPasswordRequest;
import com.example.template.auth.dto.TokenPairResponse;
import com.example.template.auth.dto.TwoFactorChallengeResponse;
import com.example.template.auth.dto.TwoFactorVerifyRequest;
import com.example.template.auth.event.PasswordResetRequestedEvent;
import com.example.template.auth.event.PasswordSetupRequestedEvent;
import com.example.template.auth.model.RefreshToken;
import com.example.template.auth.service.RefreshTokenService;
import com.example.template.generator.dto.GeneratedPasswordResponse;
import com.example.template.generator.dto.PasswordStrength;
import com.example.template.secret.dto.CreateSecretRequest;
import com.example.template.secret.dto.CustomField;
import com.example.template.secret.dto.SecretFields;
import com.example.template.secret.dto.SecretValueResponse;
import com.example.template.secret.dto.UpdateSecretRequest;
import com.example.template.secret.model.SecretType;
import com.example.template.shared.config.AppSecurityProperties;
import com.example.template.shared.config.KeyRotationProperties;
import com.example.template.shared.security.Role;
import com.example.template.user.dto.CreateUserRequest;
import com.example.template.user.dto.UpdateUserRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every record that carries a secret value, password, token or key prints "***" instead — so a
 * framework or a developer logging the object (e.g. Spring MVC or the event publisher at DEBUG)
 * never writes the value into a log.
 */
@DisplayName("No secret values in toString()")
class NoSecretsInToStringTest {

    private static final String SECRET = "s3cr3t-Canary-42";
    /** Long enough for a JWT signing secret (at least 32 bytes). */
    private static final String LONG_SECRET = SECRET + "-" + SECRET + "-" + SECRET;
    /** A valid master key: base64 of exactly 32 bytes. */
    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    static Stream<Arguments> recordsCarryingSecrets() {
        var fields = new SecretFields(SECRET, SECRET, List.of(new CustomField("PIN", SECRET)));
        var email = "alice@example.com";
        return Stream.of(
                // secret values
                arguments(
                        new CreateSecretRequest("Mail", SECRET, null, null, null, null, SecretType.LOGIN, fields),
                        SECRET),
                arguments(
                        new UpdateSecretRequest("Mail", SECRET, null, null, null, null, SecretType.LOGIN, fields),
                        SECRET),
                arguments(fields, SECRET),
                arguments(new CustomField("PIN", SECRET), SECRET),
                arguments(new SecretValueResponse(SECRET, fields), SECRET),
                arguments(new GeneratedPasswordResponse(SECRET, 80, PasswordStrength.STRONG), SECRET),
                // passwords
                arguments(new LoginRequest(email, SECRET), SECRET),
                arguments(new ResetPasswordRequest(SECRET, SECRET), SECRET),
                arguments(new CreateUserRequest(email, SECRET, Role.MEMBER), SECRET),
                arguments(new UpdateUserRequest(email, Role.MEMBER, SECRET), SECRET),
                // tokens and links that carry tokens
                arguments(new TokenPairResponse(SECRET, "Bearer", 900, SECRET), SECRET),
                arguments(new TwoFactorVerifyRequest(SECRET, SECRET), SECRET),
                arguments(new TwoFactorChallengeResponse(SECRET, 300), SECRET),
                arguments(
                        new PasswordResetRequestedEvent(
                                UUID.randomUUID(), email, "https://vault/reset?token=" + SECRET, Instant.now()),
                        SECRET),
                arguments(
                        new PasswordSetupRequestedEvent(
                                UUID.randomUUID(), email, "https://vault/reset?token=" + SECRET, Instant.now()),
                        SECRET),
                arguments(new RefreshTokenService.IssuedRefreshToken(SECRET, new RefreshToken()), SECRET),
                // keys
                arguments(
                        new AppSecurityProperties.Jwt(
                                LONG_SECRET, Duration.ofMinutes(15), Duration.ofMinutes(5), Duration.ofSeconds(60)),
                        SECRET),
                arguments(new AppSecurityProperties.Encryption(KEY), KEY),
                arguments(new KeyRotationProperties(KEY), KEY));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("recordsCarryingSecrets")
    void toString_masksTheSecret(Object record, String secret) {
        assertThat(record.toString()).doesNotContain(secret).contains("***");
    }

    @Test
    @DisplayName("an edit without a new value or password says so instead of masking nothing")
    void toString_showsWhatStaysUnchanged() {
        assertThat(new UpdateSecretRequest("Mail", "").toString()).contains("value=unchanged");
        assertThat(new UpdateUserRequest("alice@example.com", Role.MEMBER, null).toString())
                .contains("password=unchanged");
        assertThat(new KeyRotationProperties(null).toString()).contains("previousKey=unset");
    }
}