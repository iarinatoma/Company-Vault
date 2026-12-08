package com.example.template.access.service;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends time-limited access (spec 4.4, e.g. a contractor for 7 days). The access check ignores an
 * expired grant at once; this job deletes such grants every five minutes, so the member lists stay
 * clean and an expired vault grant also takes the grants inside the vault with it.
 */
@Component
public class AccessGrantExpiry {

    private static final Logger log = LoggerFactory.getLogger(AccessGrantExpiry.class);

    private final AccessControl accessControl;

    public AccessGrantExpiry(AccessControl accessControl) {
        this.accessControl = accessControl;
    }

    @Scheduled(cron = "0 */5 * * * *")
    public void removeExpiredGrants() {
        int removed = accessControl.removeExpired(Instant.now());
        if (removed > 0) {
            log.info("Removed {} expired access grants", removed);
        }
    }
}
