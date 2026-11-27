package com.example.order_service.repository;

import com.example.order_service.model.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository
        extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findAllByOrderByTimestampDesc();

    List<AuditLog> findByOrderIdOrderByTimestampAsc(
            Long orderId
    );
}
