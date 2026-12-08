package com.example.template.keys.service;

import com.example.template.audit.model.AuditAction;
import com.example.template.audit.service.AuditEventPublisher;
import com.example.template.shared.config.AppSecurityProperties;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.jspecify.annotations.Nullable;

/** Provides an exportable representation of the configured master key for the admin backup flow. */
@Service
public class MasterKeyBackupService {

    private static final Logger log = LoggerFactory.getLogger(MasterKeyBackupService.class);

    private final AppSecurityProperties.Encryption encryption;
    private final @Nullable AuditEventPublisher auditEvents;

    @Autowired
    public MasterKeyBackupService(AppSecurityProperties properties, @Nullable AuditEventPublisher auditEvents) {
        this.encryption = properties.encryption();
        this.auditEvents = auditEvents;
    }

    public MasterKeyBackupService(AppSecurityProperties properties) {
        this(properties, null);
    }

    /** Returns the standard Base64 encoding accepted by the {@code ENCRYPTION_KEY} setting. */
    public String backupValue(UUID administratorId) {
        log.info("Master key backup downloaded by administrator {}", administratorId);
        if (auditEvents != null) {
            auditEvents.publish(
                    administratorId,
                    AuditAction.EXPORTED,
                    null,
                    null,
                    "master key backup downloaded");
        }
        return Base64.getEncoder().encodeToString(encryption.keyBytes());
    }
}
