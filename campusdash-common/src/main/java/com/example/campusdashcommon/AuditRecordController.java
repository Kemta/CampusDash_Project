package com.example.campusdashcommon;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The admin's view of this service's audit log (FR-32), at {@code campusdash.audit.path}. */
@RestController
@ConditionalOnProperty("campusdash.audit.path")
public class AuditRecordController {

    private final AuditRecordRepository records;

    public AuditRecordController(AuditRecordRepository records) {
        this.records = records;
    }

    @RequiresRole(Role.ADMIN)
    @GetMapping("${campusdash.audit.path}")
    public List<AuditRecord> list() {
        return records.findAllByOrderByIdDesc();
    }
}
