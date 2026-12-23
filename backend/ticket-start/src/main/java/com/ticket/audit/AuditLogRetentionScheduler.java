package com.ticket.audit;

import com.ticket.partner.infrastructure.persistence.entity.SystemSettingJpaEntity;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataSystemSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Tự động dọn dẹp các bản ghi nhật ký hoạt động quá hạn theo cấu hình AUDIT_LOG_RETENTION_DAYS
 * trong system_settings (mặc định 3 ngày, giới hạn an toàn 1-90 ngày).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogRetentionScheduler {

    public static final String RETENTION_SETTING_KEY = "AUDIT_LOG_RETENTION_DAYS";
    public static final int DEFAULT_RETENTION_DAYS = 3;
    public static final int MIN_RETENTION_DAYS = 1;
    public static final int MAX_RETENTION_DAYS = 90;
    private static final int DELETE_BATCH_SIZE = 1000;

    private final SpringDataAdminAuditLogRepository auditLogRepository;
    private final SpringDataSystemSettingRepository systemSettingRepository;
    private final PlatformTransactionManager transactionManager;

    public int getConfiguredRetentionDays() {
        return systemSettingRepository.findBySettingKey(RETENTION_SETTING_KEY)
                .map(SystemSettingJpaEntity::getSettingValue)
                .map(val -> {
                    try {
                        int parsed = Integer.parseInt(val.trim());
                        return Math.max(MIN_RETENTION_DAYS, Math.min(MAX_RETENTION_DAYS, parsed));
                    } catch (NumberFormatException ex) {
                        return DEFAULT_RETENTION_DAYS;
                    }
                })
                .orElse(DEFAULT_RETENTION_DAYS);
    }

    @Scheduled(fixedDelayString = "${velobus.audit.retention-cleanup-interval-ms:3600000}")
    public void purgeExpiredAuditLogs() {
        int retentionDays = getConfiguredRetentionDays();
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        int totalDeleted = 0;
        while (true) {
            Integer batchDeleted = txTemplate.execute(status -> {
                List<Long> ids = auditLogRepository.findIdsOlderThan(cutoff, PageRequest.of(0, DELETE_BATCH_SIZE));
                if (ids.isEmpty()) {
                    return 0;
                }
                return auditLogRepository.deleteByIdIn(ids);
            });
            int count = batchDeleted != null ? batchDeleted : 0;
            totalDeleted += count;
            if (count < DELETE_BATCH_SIZE) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("[AUDIT-RETENTION] Purged {} audit log rows older than {} days (cutoff={})",
                    totalDeleted, retentionDays, cutoff);
        }
    }
}
