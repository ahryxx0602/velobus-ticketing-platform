package com.ticket.aop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticket.audit.AdminAuditLogJpaEntity;
import com.ticket.audit.AdminAuditLogWriter;
import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.audit.AuditDiffContext;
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
import org.springframework.web.bind.annotation.ExceptionHandler;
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
            "citizenid", "passport", "iban", "swift", "pin", "otp", "note",
            "cccd", "cmnd", "dob", "birthdate", "refresh", "cookie", "stk"
    );
    private static final Set<String> SAFE_DTO_ALLOWLIST_KEYS = Set.of(
            "id", "userid", "bookingid", "paymentid", "tripid", "stationid",
            "operatorid", "withdrawalid", "bannerid", "roleid", "runid",
            "ids", "items", "targetids", "harddelete", "restore", "softdelete",
            "deletedids", "failedcount", "successcount",
            "status", "action", "type", "rolecode", "baserole", "permissions",
            "page", "size", "enabled", "active", "locked", "commissionrate",
            "globalcommissionrate", "amount", "statementdate", "filename",
            "filechecksumsha256", "reason", "code", "position", "priority",
            "tripcode", "licenseplate", "vehicletype", "seatnumbers", "paymentmethod",
            "departuretime", "arrivaltime", "baseprice", "name", "city", "title",
            "targeturl", "retentiondays", "busoperatorid", "routeid", "driverid",
            "vehicleid", "originstationid", "destinationstationid", "totalrows",
            "seatsperrow", "viprows", "totalseats", "seatcount", "bookingcode"
    );

    private final AdminAuditLogWriter auditLogWriter;
    private final ObjectProvider<MeterRegistry> meterRegistryProvider;
    private final ObjectMapper objectMapper;
    private final ExpressionParser spelParser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();
    private static final ThreadLocal<Integer> AUDIT_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Integer> CONTROLLER_AUDIT_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Boolean> AUDITED_IN_CALL = new ThreadLocal<>();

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
        int depth = AUDIT_DEPTH.get();
        boolean isOuter = (depth == 0);
        AUDIT_DEPTH.set(depth + 1);

        long startNanos = System.nanoTime();
        Object result = null;
        String outcome = "SUCCESS";
        String errorCode = null;

        if (isOuter) {
            AuditDiffContext.clear();
            if (AUDITED_IN_CALL.get() != null) {
                AUDITED_IN_CALL.set(Boolean.TRUE);
            }
        }
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable ex) {
            outcome = "FAILED";
            errorCode = resolveErrorCode(ex);
            throw ex;
        } finally {
            try {
                if (isOuter) {
                    long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                    AuditDiffContext.DiffSnapshot diff = AuditDiffContext.get();
                    recordAuditSafely(pjp, auditable, result, outcome, errorCode, durationMs, diff);
                }
            } finally {
                if (isOuter) {
                    AUDIT_DEPTH.remove();
                    AuditDiffContext.clear();
                } else {
                    AUDIT_DEPTH.set(depth);
                }
            }
        }
    }

    @Around("@within(org.springframework.web.bind.annotation.RestController) && !@annotation(com.ticket.shared.annotation.AdminAuditable)")
    public Object auditMutatingControllerAction(ProceedingJoinPoint pjp) throws Throwable {
        if (isExceptionHandlerMethod(pjp)) {
            return pjp.proceed();
        }
        HttpInfo http = resolveHttpInfo();
        String method = http.httpMethod();
        if (method == null || "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return pjp.proceed();
        }
        String uri = http.requestUri();
        if (uri == null || shouldSkipAutoAuditUri(uri)) {
            return pjp.proceed();
        }
        // Nếu method nằm trong một outer controller call khác đang được audit, bỏ qua để tránh trùng
        int ctrlDepth = CONTROLLER_AUDIT_DEPTH.get();
        if (ctrlDepth > 0 || Boolean.TRUE.equals(AUDITED_IN_CALL.get())) {
            return pjp.proceed();
        }

        boolean isOuterCtrl = true;
        CONTROLLER_AUDIT_DEPTH.set(ctrlDepth + 1);
        long startNanos = System.nanoTime();
        Object result = null;
        String outcome = "SUCCESS";
        String errorCode = null;

        AUDITED_IN_CALL.set(Boolean.FALSE);
        AuditDiffContext.clear();
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable ex) {
            outcome = "FAILED";
            errorCode = resolveErrorCode(ex);
            throw ex;
        } finally {
            try {
                boolean handledByInner = Boolean.TRUE.equals(AUDITED_IN_CALL.get());
                if (isOuterCtrl && !handledByInner) {
                    long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                    AuditDiffContext.DiffSnapshot diff = AuditDiffContext.get();
                    recordInferredHttpAuditSafely(pjp, http, result, outcome, errorCode, durationMs, diff);
                }
            } finally {
                CONTROLLER_AUDIT_DEPTH.remove();
                AUDITED_IN_CALL.remove();
                AuditDiffContext.clear();
            }
        }
    }

    private boolean isExceptionHandlerMethod(ProceedingJoinPoint pjp) {
        if (!(pjp.getSignature() instanceof MethodSignature methodSignature)) {
            return false;
        }
        Method method = methodSignature.getMethod();
        if (method.isAnnotationPresent(ExceptionHandler.class)) {
            return true;
        }
        if (pjp.getTarget() != null) {
            Method specificMethod = AopUtils.getMostSpecificMethod(method, pjp.getTarget().getClass());
            return specificMethod.isAnnotationPresent(ExceptionHandler.class);
        }
        return false;
    }

    private boolean shouldSkipAutoAuditUri(String uri) {
        return uri.startsWith("/api/v1/payments/vnpay")
                || uri.startsWith("/api/v1/payments/webhook")
                || uri.startsWith("/api/v1/notifications/telegram/webhook")
                || uri.startsWith("/api/v1/public/upload")
                || uri.startsWith("/actuator")
                || uri.startsWith("/internal/actuator");
    }

    private void recordInferredHttpAuditSafely(ProceedingJoinPoint pjp,
                                               HttpInfo http,
                                               Object result,
                                               String outcome,
                                               String errorCode,
                                               long durationMs,
                                               AuditDiffContext.DiffSnapshot diff) {
        try {
            ActorInfo actor = resolveActorInfo(result, pjp, http.requestUri());
            String actorScope = resolveActorScope("", http.requestUri(), actor.roles());
            String resourceType = inferResourceType(http.requestUri());
            String action = inferActionName(pjp, http.httpMethod(), resourceType);
            String resourceId = inferResourceId(pjp, result);
            String summaryJson = buildRedactedSummaryJson(pjp);
            String diffJson = "SUCCESS".equals(outcome) ? buildDiffJson(diff) : null;

            AdminAuditLogJpaEntity entry = AdminAuditLogJpaEntity.builder()
                    .actorUsername(actor.username())
                    .actorUserId(actor.userId())
                    .actorRoles(actor.roles())
                    .actorScope(actorScope)
                    .action(truncate(action, 80))
                    .resourceType(truncate(resourceType, 50))
                    .resourceId(truncate(resourceId, 100))
                    .outcome(outcome)
                    .errorCode(truncate(errorCode, 80))
                    .clientIp(truncate(http.clientIp(), 64))
                    .requestUri(truncate(http.requestUri(), 255))
                    .httpMethod(truncate(http.httpMethod(), 10))
                    .summaryJson(summaryJson)
                    .diffJson(diffJson)
                    .durationMs(durationMs)
                    .build();

            auditLogWriter.write(entry);
        } catch (Exception ex) {
            log.error("[ACTIVITY-AUDIT] Failed to persist HTTP audit log for uri='{}': {}",
                    http.requestUri(), ex.getMessage(), ex);
        }
    }

    private String inferResourceType(String uri) {
        if (uri == null) return "SYSTEM";
        if (uri.contains("/auth/")) return "AUTH";
        if (uri.contains("/bookings")) return "BOOKING";
        if (uri.contains("/payments")) return "PAYMENT";
        if (uri.contains("/withdrawals") || uri.contains("/wallet")) return "WITHDRAWAL";
        if (uri.contains("/trips")) return "TRIP";
        if (uri.contains("/stations")) return "STATION";
        if (uri.contains("/vehicles")) return "VEHICLE";
        if (uri.contains("/drivers")) return "DRIVER";
        if (uri.contains("/banners")) return "BANNER";
        if (uri.contains("/operators")) return "OPERATOR";
        if (uri.contains("/users")) return "USER";
        if (uri.contains("/roles")) return "ROLE";
        if (uri.contains("/telegram")) return "TELEGRAM";
        if (uri.contains("/settings") || uri.contains("/commission") || uri.contains("/audit-logs")) return "SETTINGS";
        return "SYSTEM";
    }

    private String inferActionName(ProceedingJoinPoint pjp, String httpMethod, String resourceType) {
        String methodName = pjp.getSignature() != null ? pjp.getSignature().getName() : httpMethod;
        String snake = methodName.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
        if ("AUTH".equals(resourceType)) {
            return "AUTH_" + snake;
        }
        if (snake.startsWith(resourceType + "_")) {
            return snake;
        }
        return resourceType + "_" + snake;
    }

    private String inferResourceId(ProceedingJoinPoint pjp, Object result) {
        Object[] args = pjp.getArgs();
        if (args != null && args.length > 0) {
            if (pjp.getSignature() instanceof MethodSignature methodSignature) {
                Class<?> targetClass = pjp.getTarget() != null ? pjp.getTarget().getClass() : methodSignature.getDeclaringType();
                Method specificMethod = AopUtils.getMostSpecificMethod(methodSignature.getMethod(), targetClass);
                String[] paramNames = parameterNameDiscoverer.getParameterNames(specificMethod);
                if (paramNames != null) {
                    for (int i = 0; i < Math.min(paramNames.length, args.length); i++) {
                        if (args[i] != null && isResourceIdParamName(paramNames[i])) {
                            return String.valueOf(args[i]);
                        }
                    }
                }
            }
            for (Object arg : args) {
                if (arg instanceof Long || arg instanceof Integer) {
                    return String.valueOf(arg);
                }
            }
        }
        if (result != null) {
            try {
                Object body = result instanceof org.springframework.http.ResponseEntity<?> resp ? resp.getBody() : result;
                if (body != null) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> outer = objectMapper.convertValue(body, LinkedHashMap.class);
                    Object dataObj = outer.get("data");
                    if (dataObj instanceof Map<?, ?> data) {
                        if (data.get("bookingReference") != null) return String.valueOf(data.get("bookingReference"));
                        if (data.get("id") != null) return String.valueOf(data.get("id"));
                        if (data.get("code") != null) return String.valueOf(data.get("code"));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private boolean isResourceIdParamName(String name) {
        if (name == null) {
            return false;
        }
        return "id".equals(name)
                || name.endsWith("Id")
                || "bookingReference".equals(name)
                || "code".equals(name);
    }

    private void recordAuditSafely(ProceedingJoinPoint pjp,
                                   AdminAuditable auditable,
                                   Object result,
                                   String outcome,
                                   String errorCode,
                                   long durationMs,
                                   AuditDiffContext.DiffSnapshot diff) {
        try {
            HttpInfo http = resolveHttpInfo();
            ActorInfo actor = resolveActorInfo(result, pjp, http.requestUri());
            String actorScope = resolveActorScope(auditable.scope(), http.requestUri(), actor.roles());
            String resourceId = evaluateResourceId(pjp, auditable.resourceIdSpel(), result);
            String summaryJson = auditable.includeSummary() ? buildRedactedSummaryJson(pjp) : null;
            String diffJson = "SUCCESS".equals(outcome) ? buildDiffJson(diff) : null;

            AdminAuditLogJpaEntity entry = AdminAuditLogJpaEntity.builder()
                    .actorUsername(actor.username())
                    .actorUserId(actor.userId())
                    .actorRoles(actor.roles())
                    .actorScope(actorScope)
                    .action(truncate(auditable.action(), 80))
                    .resourceType(truncate(auditable.resourceType(), 50))
                    .resourceId(truncate(resourceId, 100))
                    .outcome(outcome)
                    .errorCode(truncate(errorCode, 80))
                    .clientIp(truncate(http.clientIp(), 64))
                    .requestUri(truncate(http.requestUri(), 255))
                    .httpMethod(truncate(http.httpMethod(), 10))
                    .summaryJson(summaryJson)
                    .diffJson(diffJson)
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
            return truncateJsonSafely(json);
        } catch (Exception ex) {
            return "{\"_error\":\"summary_serialization_failed\"}";
        }
    }

    private String truncateJsonSafely(String json) throws Exception {
        if (json.length() <= MAX_SUMMARY_LENGTH) {
            return json;
        }
        return objectMapper.writeValueAsString(Map.of(
                "_truncated", true,
                "originalLength", json.length(),
                "preview", json.substring(0, Math.min(1800, json.length()))
        ));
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

    private String buildDiffJson(AuditDiffContext.DiffSnapshot diff) {
        if (diff == null || (diff.before().isEmpty() && diff.after().isEmpty())) {
            return null;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("before", sanitizeDiffMap(diff.before()));
            payload.put("after", sanitizeDiffMap(diff.after()));
            String json = objectMapper.writeValueAsString(payload);
            return truncateJsonSafely(json);
        } catch (Exception ex) {
            return null;
        }
    }

    private Map<String, Object> sanitizeDiffMap(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey();
            sanitized.put(key, isSensitiveKey(key) ? "[REDACTED]" : sanitizeDiffValue(entry.getValue(), 0));
        }
        return sanitized;
    }

    private Object sanitizeDiffValue(Object value, int depth) {
        if (value == null || value instanceof Number || value instanceof Boolean) {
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
                sanitized.put(key, isSensitiveKey(key) ? "[REDACTED]" : sanitizeDiffValue(entry.getValue(), depth + 1));
            }
            return sanitized;
        }
        if (value instanceof Collection<?> col) {
            return col.stream().limit(20).map(item -> sanitizeDiffValue(item, depth + 1)).toList();
        }
        return value;
    }

    private String resolveActorScope(String explicitScope, String requestUri, String actorRoles) {
        if (explicitScope != null && !explicitScope.isBlank()) {
            String upper = explicitScope.trim().toUpperCase(Locale.ROOT);
            if ("ADMIN".equals(upper) || "OPERATOR".equals(upper) || "CUSTOMER".equals(upper)) {
                return upper;
            }
        }
        if (requestUri != null) {
            if (requestUri.startsWith("/api/v1/admin")) {
                return "ADMIN";
            }
            if (requestUri.startsWith("/api/v1/partners")) {
                return "OPERATOR";
            }
        }
        if (actorRoles != null) {
            if (actorRoles.contains("ROLE_ADMIN")) {
                return "ADMIN";
            }
            if (actorRoles.contains("ROLE_OPERATOR")) {
                return "OPERATOR";
            }
        }
        return "CUSTOMER";
    }

    private ActorInfo resolveActorInfo(Object result, ProceedingJoinPoint pjp, String requestUri) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            ActorInfo fromResult = extractActorFromResult(result);
            if (fromResult != null) {
                return fromResult;
            }
            if (requestUri != null && requestUri.contains("/api/v1/auth/login") && pjp != null) {
                String attemptedUsername = extractUsernameFromArgs(pjp.getArgs());
                if (attemptedUsername != null) {
                    return new ActorInfo(truncate(attemptedUsername, 100), null, "ANONYMOUS");
                }
            }
            return new ActorInfo("ANONYMOUS", null, "ANONYMOUS");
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

    @SuppressWarnings("unchecked")
    private ActorInfo extractActorFromResult(Object result) {
        if (result == null) {
            return null;
        }
        try {
            Object body = result;
            if (result instanceof org.springframework.http.ResponseEntity<?> resp) {
                body = resp.getBody();
            }
            if (body == null) {
                return null;
            }
            Map<String, Object> outer = objectMapper.convertValue(body, LinkedHashMap.class);
            Object dataObj = outer.containsKey("data") && outer.get("data") instanceof Map ? outer.get("data") : outer;
            if (!(dataObj instanceof Map<?, ?> data)) {
                return null;
            }
            Object userObj = data.get("user") instanceof Map ? data.get("user") : data;
            if (!(userObj instanceof Map<?, ?> userMap)) {
                return null;
            }
            String username = userMap.get("username") != null ? String.valueOf(userMap.get("username")) : null;
            Long userId = userMap.get("id") instanceof Number n ? n.longValue() : null;
            String role = userMap.get("role") != null ? String.valueOf(userMap.get("role")) : "CUSTOMER";
            if (username == null || username.isBlank()) {
                return null;
            }
            String normalizedRole = role.startsWith("ROLE_") ? role : "ROLE_" + role.toUpperCase(Locale.ROOT);
            return new ActorInfo(truncate(username, 100), userId, truncate(normalizedRole, 255));
        } catch (Exception ex) {
            return null;
        }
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

    @SuppressWarnings("unchecked")
    private String extractUsernameFromArgs(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            if (arg == null || arg instanceof Number || arg instanceof Boolean || arg instanceof CharSequence) {
                continue;
            }
            try {
                Map<String, Object> map = arg instanceof Map<?, ?>
                        ? (Map<String, Object>) arg
                        : objectMapper.convertValue(arg, LinkedHashMap.class);
                Object usernameObj = map.get("username");
                if (usernameObj != null) {
                    String username = String.valueOf(usernameObj).trim();
                    if (!username.isBlank()) {
                        return username;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private HttpInfo resolveHttpInfo() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return new HttpInfo(null, null, null);
        }
        HttpServletRequest req = attrs.getRequest();
        String remoteAddr = req.getRemoteAddr();
        String ip = remoteAddr;
        if (isTrustedProxy(remoteAddr)) {
            String forwardedFor = req.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                ip = forwardedFor.split(",")[0].trim();
            }
        }
        return new HttpInfo(ip, req.getRequestURI(), req.getMethod());
    }

    private boolean isTrustedProxy(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        String addr = remoteAddr.trim();
        if ("127.0.0.1".equals(addr) || "::1".equals(addr) || "0:0:0:0:0:0:0:1".equals(addr)) {
            return true;
        }
        if (addr.startsWith("10.") || addr.startsWith("192.168.")) {
            return true;
        }
        if (addr.startsWith("172.")) {
            String[] parts = addr.split("\\.");
            if (parts.length >= 2) {
                try {
                    int secondOctet = Integer.parseInt(parts[1]);
                    return secondOctet >= 16 && secondOctet <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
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
