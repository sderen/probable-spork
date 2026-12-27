package com.selcukgulderen.ticketing.audit;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One fact about who did what. Never updated. */
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID actorId;
    @Enumerated(EnumType.STRING)
    private AuditAction action;
    private String resourceType;
    private UUID resourceId;
    private String ip;
    private String userAgent;
    private Instant createdAt;

    protected AuditLog() {
    }

    AuditLog(UUID actorId, AuditAction action, String resourceType, UUID resourceId,
             String ip, String userAgent, Instant createdAt) {
        this.actorId = actorId;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.ip = ip;
        this.userAgent = userAgent;
        this.createdAt = createdAt;
    }

    public UUID getActorId() {
        return actorId;
    }

    public AuditAction getAction() {
        return action;
    }

    public UUID getResourceId() {
        return resourceId;
    }
}
