package com.ticket.audit;

import com.ticket.identity.infrastructure.persistence.repository.SpringDataUserRepository;
import com.ticket.partner.infrastructure.persistence.entity.SystemSettingJpaEntity;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataSystemSettingRepository;
import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.audit.AuditDiffContext;
import com.ticket.shared.dto.ApiResponse;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.exception.BusinessException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class AuditLogController {

    private final SpringDataAdminAuditLogRepository auditLogRepository;
    private final SpringDataSystemSettingRepository systemSettingRepository;
    private final AuditLogRetentionScheduler retentionScheduler;
    private final SpringDataUserRepository userRepository;

    @GetMapping("/api/v1/admin/audit-logs")
    public ResponseEntity<ApiResponse<PageResponse<AdminAuditLogDto>>> getAdminAuditLogs(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        String normalizedScope = normalizeOptionalUpper(scope);
        if (normalizedScope != null && !List.of("ADMIN", "OPERATOR", "CUSTOMER").contains(normalizedScope)) {
            throw new BusinessException("INVALID_AUDIT_SCOPE", "Phạm vi log không hợp lệ (chỉ hỗ trợ ADMIN, OPERATOR, CUSTOMER)");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));

        Page<AdminAuditLogJpaEntity> result = executeAuditLogSearch(
                normalizedScope, null, outcome, action, keyword, from, to, safePage, safeSize
        );

        List<AdminAuditLogDto> items = result.getContent().stream().map(AdminAuditLogDto::fromEntity).toList();
        return ResponseEntity.ok(ApiResponse.ok(
                "Lấy danh sách nhật ký hoạt động thành công",
                PageResponse.of(items, safePage, safeSize, result.getTotalElements())
        ));
    }

    @GetMapping("/api/v1/admin/audit-logs/retention")
    public ResponseEntity<ApiResponse<RetentionConfigResponse>> getRetentionConfig() {
        return ResponseEntity.ok(ApiResponse.ok(
                "Lấy cấu hình thời gian lưu trữ nhật ký thành công",
                new RetentionConfigResponse(
                        retentionScheduler.getConfiguredRetentionDays(),
                        AuditLogRetentionScheduler.MIN_RETENTION_DAYS,
                        AuditLogRetentionScheduler.MAX_RETENTION_DAYS
                )
        ));
    }

    @PutMapping("/api/v1/admin/audit-logs/retention")
    @Transactional
    @AdminAuditable(action = "AUDIT_RETENTION_UPDATE", resourceType = "SETTINGS", resourceIdSpel = "'AUDIT_LOG_RETENTION_DAYS'")
    public ResponseEntity<ApiResponse<RetentionConfigResponse>> updateRetentionConfig(
            @Valid @RequestBody UpdateRetentionRequest request
    ) {
        int prevDays = retentionScheduler.getConfiguredRetentionDays();
        int newDays = request.retentionDays();

        SystemSettingJpaEntity setting = systemSettingRepository.findBySettingKey(AuditLogRetentionScheduler.RETENTION_SETTING_KEY)
                .orElseGet(() -> {
                    SystemSettingJpaEntity s = new SystemSettingJpaEntity();
                    s.setSettingKey(AuditLogRetentionScheduler.RETENTION_SETTING_KEY);
                    return s;
                });
        setting.setSettingValue(String.valueOf(newDays));
        setting.setDescription("Số ngày lưu trữ nhật ký hoạt động hệ thống (1-90 ngày)");
        systemSettingRepository.save(setting);

        AuditDiffContext.record(
                Map.of("retentionDays", prevDays),
                Map.of("retentionDays", newDays)
        );

        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật thời gian lưu trữ nhật ký thành công",
                new RetentionConfigResponse(
                        newDays,
                        AuditLogRetentionScheduler.MIN_RETENTION_DAYS,
                        AuditLogRetentionScheduler.MAX_RETENTION_DAYS
                )
        ));
    }

    @GetMapping("/api/v1/partners/activity-logs")
    public ResponseEntity<ApiResponse<PageResponse<PersonalActivityLogDto>>> getOperatorActivityLogs(
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long userId = resolveCurrentUserId();
        return queryPersonalLogs(userId, "OPERATOR", outcome, action, keyword, from, to, page, size);
    }

    @GetMapping("/api/v1/auth/me/activity-logs")
    public ResponseEntity<ApiResponse<PageResponse<PersonalActivityLogDto>>> getCustomerActivityLogs(
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long userId = resolveCurrentUserId();
        return queryPersonalLogs(userId, null, outcome, action, keyword, from, to, page, size);
    }

    private ResponseEntity<ApiResponse<PageResponse<PersonalActivityLogDto>>> queryPersonalLogs(
            Long userId,
            String scope,
            String outcome,
            String action,
            String keyword,
            LocalDate from,
            LocalDate to,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, size));

        Page<AdminAuditLogJpaEntity> result = executeAuditLogSearch(
                scope, userId, outcome, action, keyword, from, to, safePage, safeSize
        );

        List<PersonalActivityLogDto> items = result.getContent().stream()
                .map(PersonalActivityLogDto::fromEntity)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(
                "Lấy lịch sử hoạt động thành công",
                PageResponse.of(items, safePage, safeSize, result.getTotalElements())
        ));
    }

    private Long resolveCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new BusinessException("UNAUTHORIZED", "Vui lòng đăng nhập để xem lịch sử hoạt động");
        }
        Object details = auth.getDetails();
        if (details instanceof Map<?, ?> map && map.get("userId") instanceof Number n) {
            return n.longValue();
        }
        if (details instanceof Number n) {
            return n.longValue();
        }
        return userRepository.findByUsername(auth.getName())
                .map(u -> u.getId())
                .orElseThrow(() -> new BusinessException("UNAUTHORIZED", "Không xác định được tài khoản người dùng"));
    }

    private Page<AdminAuditLogJpaEntity> executeAuditLogSearch(
            String actorScope,
            Long actorUserId,
            String outcome,
            String action,
            String keyword,
            LocalDate from,
            LocalDate to,
            int safePage,
            int safeSize
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException("INVALID_DATE_RANGE", "Ngày bắt đầu không được lớn hơn ngày kết thúc");
        }
        String normalizedOutcome = normalizeOptionalUpper(outcome);
        if (normalizedOutcome != null && !"SUCCESS".equals(normalizedOutcome) && !"FAILED".equals(normalizedOutcome)) {
            throw new BusinessException("INVALID_OUTCOME", "Trạng thái kết quả không hợp lệ (chỉ hỗ trợ SUCCESS, FAILED)");
        }
        LocalDateTime fromTime = from != null ? from.atStartOfDay() : null;
        LocalDateTime toExclusive = to != null ? to.plusDays(1).atStartOfDay() : null;

        return auditLogRepository.searchLogs(
                actorScope,
                actorUserId,
                normalizedOutcome,
                normalizeOptionalUpper(action),
                fromTime,
                toExclusive,
                normalizeAndEscapeKeyword(keyword),
                PageRequest.of(safePage, safeSize)
        );
    }

    private String normalizeOptionalUpper(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeAndEscapeKeyword(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public record UpdateRetentionRequest(
            @NotNull(message = "Số ngày lưu trữ không được để trống")
            @Min(value = 1, message = "Thời gian lưu trữ tối thiểu là 1 ngày")
            @Max(value = 90, message = "Thời gian lưu trữ tối đa là 90 ngày")
            Integer retentionDays
    ) {}

    public record RetentionConfigResponse(int retentionDays, int minDays, int maxDays) {}

    public record AdminAuditLogDto(
            Long id,
            LocalDateTime createdAt,
            String actorUsername,
            Long actorUserId,
            String actorRoles,
            String actorScope,
            String action,
            String resourceType,
            String resourceId,
            String outcome,
            String errorCode,
            String clientIp,
            String requestUri,
            String httpMethod,
            String summaryJson,
            String diffJson,
            Long durationMs
    ) {
        public static AdminAuditLogDto fromEntity(AdminAuditLogJpaEntity e) {
            return new AdminAuditLogDto(
                    e.getId(),
                    e.getCreatedAt(),
                    e.getActorUsername(),
                    e.getActorUserId(),
                    e.getActorRoles(),
                    e.getActorScope(),
                    e.getAction(),
                    e.getResourceType(),
                    e.getResourceId(),
                    e.getOutcome(),
                    e.getErrorCode(),
                    e.getClientIp(),
                    e.getRequestUri(),
                    e.getHttpMethod(),
                    e.getSummaryJson(),
                    e.getDiffJson(),
                    e.getDurationMs()
            );
        }
    }

    /**
     * DTO dành riêng cho Operator và Customer: ẩn actorRoles và diffJson nội bộ.
     */
    public record PersonalActivityLogDto(
            Long id,
            LocalDateTime createdAt,
            String actorUsername,
            String action,
            String resourceType,
            String resourceId,
            String outcome,
            String errorCode,
            String clientIp,
            String requestUri,
            String httpMethod,
            String summaryJson,
            Long durationMs
    ) {
        public static PersonalActivityLogDto fromEntity(AdminAuditLogJpaEntity e) {
            return new PersonalActivityLogDto(
                    e.getId(),
                    e.getCreatedAt(),
                    e.getActorUsername(),
                    e.getAction(),
                    e.getResourceType(),
                    e.getResourceId(),
                    e.getOutcome(),
                    e.getErrorCode(),
                    e.getClientIp(),
                    e.getRequestUri(),
                    e.getHttpMethod(),
                    e.getSummaryJson(),
                    e.getDurationMs()
            );
        }
    }
}
