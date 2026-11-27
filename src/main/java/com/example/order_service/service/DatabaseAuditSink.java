package com.example.order_service.service;

import com.example.campusdashcommon.AuditAspect;
import com.example.order_service.model.AuditLog;
import com.example.order_service.repository.AuditLogRepository;

import org.springframework.stereotype.Component;

@Component
public class DatabaseAuditSink implements AuditAspect.Sink {

    private final AuditLogRepository repository;

    public DatabaseAuditSink(
            AuditLogRepository repository
    ) {
        this.repository = repository;
    }

    @Override
    public void save(AuditAspect.Event event) {

        AuditLog auditLog = new AuditLog(
                event.orderId(),
                event.actorId(),
                event.action(),
                event.oldValue(),
                event.newValue()
        );

        repository.save(auditLog);
    }
}
