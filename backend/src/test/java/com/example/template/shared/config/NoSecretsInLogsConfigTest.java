package com.example.template.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Guards the settings that keep secret values out of the logs even when someone switches on
 * DEBUG or TRACE: SQL parameter values and request/response bodies are never written.
 */
@DisplayName("Logging configuration keeps secret values out of the logs")
class NoSecretsInLogsConfigTest {

    private static Properties applicationProperties() throws IOException {
        var properties = new Properties();
        try (InputStream in = Objects.requireNonNull(
                NoSecretsInLogsConfigTest.class.getResourceAsStream("/application.properties"),
                "application.properties not found")) {
            properties.load(in);
        }
        return properties;
    }

    @Test
    @DisplayName("SQL parameter values (encrypted values, password and token hashes) are never logged")
    void sqlParameterValues_areNeverLogged() throws IOException {
        var properties = applicationProperties();

        assertThat(properties)
                .containsEntry("spring.jpa.show-sql", "false")
                .containsEntry("logging.level.org.hibernate.orm.jdbc.bind", "OFF")
                .containsEntry("logging.level.org.hibernate.orm.jdbc.extract", "OFF");
    }

    @Test
    @DisplayName("request and response bodies (passwords, secret values, tokens) are never logged")
    void requestBodies_areNeverLogged() throws IOException {
        var properties = applicationProperties();

        assertThat(properties)
                .containsEntry("spring.mvc.log-request-details", "false")
                .containsEntry("logging.level.org.springframework.web.servlet.mvc.method.annotation", "INFO");
    }
}