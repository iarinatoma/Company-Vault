package com.example.template.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

@DisplayName("TrashProperties")
class TrashPropertiesTest {

    private static TrashProperties bind(Map<String, String> properties) {
        var binder = new Binder(new MapConfigurationPropertySource(properties));
        return binder.bindOrCreate("app.trash", TrashProperties.class);
    }

    @Test
    @DisplayName("deleted secrets stay 30 days in the trash unless configured otherwise")
    void retention_defaultsTo30DaysAndCanBeChanged() {
        assertThat(bind(Map.of()).retention()).isEqualTo(Duration.ofDays(30));
        assertThat(bind(Map.of("app.trash.retention", "7d")).retention()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("a retention of zero or less is refused")
    void retention_mustBePositive() {
        assertThatThrownBy(() -> new TrashProperties(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TrashProperties(Duration.ofDays(-1))).isInstanceOf(IllegalArgumentException.class);
    }
}