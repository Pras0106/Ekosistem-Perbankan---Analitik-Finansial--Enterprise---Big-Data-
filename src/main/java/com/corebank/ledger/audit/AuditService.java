package com.corebank.ledger.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void log(String entityName, String entityId, String action, String details) {
        AuditLog entry = AuditLog.create(entityName, entityId, action, details);
        auditLogRepository.save(entry);
    }
}
