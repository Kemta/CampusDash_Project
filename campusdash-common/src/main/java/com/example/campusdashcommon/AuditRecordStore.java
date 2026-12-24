package com.example.campusdashcommon;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Saves audited actions in the service's own database, so they are recorded even when other services are down. Only
 * in services that set {@code campusdash.audit.path}.
 */
@Component
@ConditionalOnProperty("campusdash.audit.path")
public class AuditRecordStore implements AuditAspect.ActionSink {

    private final AuditRecordRepository records;

    public AuditRecordStore(AuditRecordRepository records) {
        this.records = records;
    }

    @Override
    public void save(AuditRecord record) {
        records.save(record);
    }
}
