package com.ticket.aop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticket.audit.AdminAuditLogJpaEntity;
import com.ticket.audit.AdminAuditLogWriter;
import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.exception.BusinessException;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AOP Aspect ghi nhận Audit Trail cho các thao tác quản trị & tài chính trọng yếu (@AdminAuditable).
 * - Ghi trong REQUIRES_NEW qua AdminAuditLogWriter (lưu được cả FAILED/Rollback).
 * - Tự động redact các trường nhạy cảm (password, token, secret, accountNumber...).
 * - Fail-safe: lỗi ghi bảng audit không bao giờ làm rollback lệnh nghiệp vụ đã thành công.
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 40)
public class AdminAuditAspect {

    private static final int MAX_SUMMARY_LENGTH = 2000;
    private static final int MAX_STRING_VALUE_LENGTH = 500;
    private static final Set<String> SENSITIVE_KEY_FRAGMENTS = Set.of(
            "password", "newpassword", "oldpassword", "secret", "token", "jwt",
            "credential", "accountnumber", "accountholder", "bankname", "card", "cvv",
            "signature", "apikey", "privatekey", "email", "phone", "mobile",
            "fullname", "firstname", "lastname", "address", "taxcode", "idcard",
            "citizenid", "passport", "iban", "swift", "pin", "otp", "note"
    );
    private static final Set<String> SAFE_DTO_ALLOWLIST_KEYS = Set.of(
            "id", "userid", "bookingid", "paymentid", "tripid", "stationid",
            "operatorid", "withdrawalid", "bannerid", "roleid", "runid",
            "ids", "items", "targetids", "harddelete", "restore", "softdelete",
            "deletedids", "failedcount", "successcount",
            "status", "action", "type", "rolecode", "baserole", "permissions",
            "page", "size", "enabled", "active", "locked", "commissionrate",
            "globalcommissionrate", "amount", "statementdate", "filename",
            "filechecksumsha256", "reason", "code", "position", "priority"
    );

    private final AdminAuditLogWriter auditLogWriter;
    private final ObjectProvider<MeterRegistry> meterRegistryProvider;
    private final ObjectMapper objectMapper;
    private final ExpressionParser spelParser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    public AdminAuditAspect(
            AdminAuditLogWriter auditLogWriter,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            ObjectProvider<ObjectMapper> objectMapperProvider) {
        this.auditLogWriter = auditLogWriter;
        this.meterRegistryProvider = meterRegistryProvider;
        this.objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
    }

    @Around("@annotation(auditable)")
    public Object auditAdminAction(ProceedingJoinPoint pjp, AdminAuditable auditable) throws Throwable {
        long startNanos = System.nanoTime();
        Object result = null;
        String outcome = "SUCCESS";
        String errorCode = null;

        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable ex) {
            outcome = "FAILED";
            errorCode = resolveErrorCode(ex);
            throw ex;
        } finally {
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            recordAuditSafely(pjp, auditable, result, outcome, errorCode, durationMs);
        }
    }

    private void recordAuditSafely(ProceedingJoinPoint pjp,
                                   AdminAuditable auditable,
                                   Object result,
                                   String outcome,
                                   String errorCode,
                                   long durationMs) {
        try {
            ActorInfo actor = resolveActorInfo();
            HttpInfo http = resolveHttpInfo();
            String resourceId = evaluateResourceId(pjp, auditable.resourceIdSpel(), result);
            String summaryJson = auditable.includeSummary() ? buildRedactedSummaryJson(pjp) : null;

            AdminAuditLogJpaEntity entry = AdminAuditLogJpaEntity.builder()
                    .actorUsername(actor.username())
                    .actorUserId(actor.userId())
                    .actorRoles(actor.roles())
                    .action(truncate(auditable.action(), 80))
                    .resourceType(truncate(auditable.resourceType(), 50))
                    .resourceId(truncate(resourceId, 100))
                    .outcome(outcome)
                    .errorCode(truncate(errorCode, 80))
                    .clientIp(truncate(http.clientIp(), 64))
                    .requestUri(truncate(http.requestUri(), 255))
                    .httpMethod(truncate(http.httpMethod(), 10))
                    .summaryJson(summaryJson)
                    .durationMs(durationMs)
                    .build();

            auditLogWriter.write(entry);
        } catch (Exception ex) {
            log.error("[ADMIN-AUDIT] Failed to persist audit log for action='{}', resourceType='{}': {}",
                    auditable.action(), auditable.resourceType(), ex.getMessage(), ex);
            MeterRegistry registry = meterRegistryProvider.getIfAvailable();
            if (registry != null) {
                registry.counter("velobus.audit.write.failure", "action", auditable.action()).increment();
            }
        }
    }

    private String evaluateResourceId(ProceedingJoinPoint pjp, String spel, Object result) {
        if (spel == null || spel.isBlank() || !(pjp.getSignature() instanceof MethodSignature methodSignature)) {
            return null;
        }
        try {
            Class<?> targetClass = pjp.getTarget() != null ? pjp.getTarget().getClass() : methodSignature.getDeclaringType();
            Method specificMethod = AopUtils.getMostSpecificMethod(methodSignature.getMethod(), targetClass);
            MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(
                    pjp.getTarget(), specificMethod, pjp.getArgs(), parameterNameDiscoverer);
            context.setVariable("result", result);
            Object evaluated = spelParser.parseExpression(spel).getValue(context);
            return evaluated != null ? String.valueOf(evaluated) : null;
        } catch (Exception ex) {
            log.debug("[ADMIN-AUDIT] Could not evaluate resourceIdSpel '{}': {}", spel, ex.getMessage());
            return null;
        }
    }

    String buildRedactedSummaryJson(ProceedingJoinPoint pjp) {
        if (!(pjp.getSignature() instanceof MethodSignature methodSignature)) {
            return null;
        }
        try {
            Class<?> targetClass = pjp.getTarget() != null ? pjp.getTarget().getClass() : methodSignature.getDeclaringType();
            Method specificMethod = AopUtils.getMostSpecificMethod(methodSignature.getMethod(), targetClass);
            String[] paramNames = parameterNameDiscoverer.getParameterNames(specificMethod);
            Object[] args = pjp.getArgs();
            if (args == null || args.length == 0) {
                return null;
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            for (int i = 0; i < args.length; i++) {
                String paramName = (paramNames != null && i < paramNames.length && paramNames[i] != null)
                        ? paramNames[i]
                        : "arg" + i;
                if (isSensitiveKey(paramName)) {
                    summary.put(paramName, "[REDACTED]");
                } else {
                    summary.put(paramName, sanitizeValue(args[i], 0));
                }
            }
            String json = objectMapper.writeValueAsString(summary);
            if (json.length() <= MAX_SUMMARY_LENGTH) {
                return json;
            }
            return objectMapper.writeValueAsString(Map.of(
                    "_truncated", true,
                    "originalLength", json.length(),
                    "preview", json.substring(0, Math.min(1800, json.length()))
            ));
        } catch (Exception ex) {
            return "{\"_error\":\"summary_serialization_failed\"}";
        }
    }

    private Object sanitizeValue(Object value, int depth) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Enum<?> || value instanceof java.time.temporal.Temporal) {
            return value.toString();
        }
        if (value instanceof CharSequence seq) {
            String s = seq.toString();
            return s.length() > MAX_STRING_VALUE_LENGTH ? s.substring(0, MAX_STRING_VALUE_LENGTH) + "..." : s;
        }
        if (depth >= 2) {
            return value.getClass().getSimpleName();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                sanitized.put(key, isRedactedDtoKey(key) ? "[REDACTED]" : sanitizeValue(entry.getValue(), depth + 1));
            }
            return sanitized;
        }
        if (value instanceof Collection<?> col) {
            return col.stream().limit(20).map(item -> sanitizeValue(item, depth + 1)).toList();
        }
        // Plain DTO / POJO -> allowlist-first fail-closed sanitization
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> rawMap = objectMapper.convertValue(value, LinkedHashMap.class);
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : rawMap.entrySet()) {
                String key = entry.getKey();
                sanitized.put(key, isRedactedDtoKey(key) ? "[REDACTED]" : sanitizeValue(entry.getValue(), depth + 1));
            }
            return sanitized;
        } catch (Exception ex) {
            return value.getClass().getSimpleName();
        }
    }

    private boolean isRedactedDtoKey(String key) {
        if (key == null || isSensitiveKey(key)) {
            return true;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return !SAFE_DTO_ALLOWLIST_KEYS.contains(normalized);
    }

    private boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return SENSITIVE_KEY_FRAGMENTS.stream().anyMatch(lower::contains);
    }

    private ActorInfo resolveActorInfo() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return new ActorInfo("SYSTEM", null, "SYSTEM");
        }
        String username = auth.getName() != null && !auth.getName().isBlank() ? auth.getName() : "UNKNOWN";
        String roles = auth.getAuthorities() == null ? "" : auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .sorted()
                .collect(Collectors.joining(","));
        if (roles.isBlank()) {
            roles = "AUTHENTICATED";
        }
        Long userId = extractUserId(auth);
        return new ActorInfo(truncate(username, 100), userId, truncate(roles, 255));
    }

    private Long extractUserId(Authentication auth) {
        Object details = auth.getDetails();
        if (details instanceof Map<?, ?> detailsMap && detailsMap.get("userId") instanceof Number n) {
            return n.longValue();
        }
        if (details instanceof Number n) {
            return n.longValue();
        }
        if (auth.getPrincipal() instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    private HttpInfo resolveHttpInfo() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return new HttpInfo(null, null, null);
        }
        HttpServletRequest req = attrs.getRequest();
        String forwardedFor = req.getHeader("X-Forwarded-For");
        String ip = (forwardedFor != null && !forwardedFor.isBlank())
                ? forwardedFor.split(",")[0].trim()
                : req.getRemoteAddr();
        return new HttpInfo(ip, req.getRequestURI(), req.getMethod());
    }

    private String resolveErrorCode(Throwable ex) {
        if (ex instanceof BusinessException be && be.getCode() != null) {
            return be.getCode();
        }
        return ex.getClass().getSimpleName();
    }

    private String truncate(String val, int maxLen) {
        if (val == null || val.length() <= maxLen) {
            return val;
        }
        return val.substring(0, maxLen);
    }

    private record ActorInfo(String username, Long userId, String roles) {}
    private record HttpInfo(String clientIp, String requestUri, String httpMethod) {}
}
