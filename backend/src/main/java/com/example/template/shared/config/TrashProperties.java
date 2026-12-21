package com.example.template.shared.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How long a deleted secret stays in the trash before it is deleted for good
 * ({@code app.trash.retention}, default 30 days).
 */
@ConfigurationProperties(prefix = "app.trash")
public record TrashProperties(@DefaultValue("30d") Duration retention) {

    public TrashProperties {
        if (retention.isZero() || retention.isNegative()) {
            throw new IllegalArgumentException("app.trash.retention must be positive");
        }
    }
}