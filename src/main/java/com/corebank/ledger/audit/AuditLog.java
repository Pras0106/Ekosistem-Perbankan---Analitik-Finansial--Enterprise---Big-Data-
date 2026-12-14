package com.corebank.ledger.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Append-only audit log entry for security and compliance traceability.
 */
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "entity_name", length = 50, nullable = false, updatable = false)
    private String entityName;

    @Column(name = "entity_id", length = 36, nullable = false, updatable = false)
    private String entityId;

    @Column(name = "action", length = 50, nullable = false, updatable = false)
    private String action;

    @Lob
    @Column(name = "details", columnDefinition = "CLOB", updatable = false)
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected AuditLog() {
        // Required by JPA
    }

    public static AuditLog create(String entityName, String entityId, String action, String details) {
        AuditLog log = new AuditLog();
        log.entityName = entityName;
        log.entityId = entityId;
        log.action = action;
        log.details = details;
        log.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return log;
    }

    public Long getId() {
        return id;
    }

    public String getEntityName() {
        return entityName;
    }

    public String getEntityId() {
        return entityId;
    }

    public String getAction() {
        return action;
    }

    public String getDetails() {
        return details;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
