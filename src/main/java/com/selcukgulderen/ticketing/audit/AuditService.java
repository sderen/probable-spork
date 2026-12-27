package com.selcukgulderen.ticketing.audit;

import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditService {

    private static final int MAX_USER_AGENT = 255;

    private final AuditLogRepository repository;
    private final Clock clock;

    AuditService(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Joins the caller's transaction, and refuses to run without one: the change and its audit row
     * are saved together or not at all.
     *
     * @param actorId null when the system itself acts, or when the person is unknown
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, AuditAction action, String resourceType, UUID resourceId) {
        String ip = null;
        String userAgent = null;
        // Empty for scheduled jobs, which have no HTTP request.
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            ip = attributes.getRequest().getRemoteAddr();
            userAgent = truncate(attributes.getRequest().getHeader(HttpHeaders.USER_AGENT));
        }
        repository.save(new AuditLog(actorId, action, resourceType, resourceId, ip, userAgent, clock.instant()));
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_USER_AGENT ? value : value.substring(0, MAX_USER_AGENT);
    }
}
