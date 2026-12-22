package com.ticket.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writer chuyên biệt chạy trong REQUIRES_NEW transaction độc lập để bản ghi Audit Trail
 * được lưu bền vững cho cả thao tác SUCCESS lẫn FAILED (kể cả khi transaction chính rollback).
 */
@Service
@RequiredArgsConstructor
public class AdminAuditLogWriter {

    private final SpringDataAdminAuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AdminAuditLogJpaEntity write(AdminAuditLogJpaEntity entry) {
        return auditLogRepository.save(entry);
    }
}
