package com.ticket.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * BE-HIGH-04: Distributed Redis-backed (with bounded in-memory fallback) Rate Limiting Filter
 * protecting brute-force and abuse-prone endpoints:
 * - POST /api/v1/auth/login
 * - POST /api/v1/auth/register
 * - POST /api/v1/public/upload
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_LOCAL_BUCKETS = 10_000;

    private static final DefaultRedisScript<Long> INCR_EXPIRE_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]) " +
            "if current == 1 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) end " +
            "return current",
            Long.class
    );

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final boolean enabled;
    private final long windowSeconds;
    private final long loginMaxRequests;
    private final long registerMaxRequests;
    private final long uploadMaxRequests;
    private final int maxLocalBuckets;

    private final ConcurrentHashMap<String, LocalWindow> localCounters = new ConcurrentHashMap<>();

    @Autowired
    public ApiRateLimitFilter(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            @Value("${app.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.security.rate-limit.window-seconds:60}") long windowSeconds,
            @Value("${app.security.rate-limit.login-max-requests:15}") long loginMaxRequests,
            @Value("${app.security.rate-limit.register-max-requests:10}") long registerMaxRequests,
            @Value("${app.security.rate-limit.upload-max-requests:20}") long uploadMaxRequests
    ) {
        this(redisTemplateProvider, enabled, windowSeconds, loginMaxRequests, registerMaxRequests, uploadMaxRequests, MAX_LOCAL_BUCKETS);
    }

    ApiRateLimitFilter(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            boolean enabled,
            long windowSeconds,
            long loginMaxRequests,
            long registerMaxRequests,
            long uploadMaxRequests,
            int maxLocalBuckets
    ) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.enabled = enabled;
        this.windowSeconds = Math.max(1L, windowSeconds);
        this.loginMaxRequests = Math.max(1L, loginMaxRequests);
        this.registerMaxRequests = Math.max(1L, registerMaxRequests);
        this.uploadMaxRequests = Math.max(1L, uploadMaxRequests);
        this.maxLocalBuckets = Math.max(1, maxLocalBuckets);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!enabled || !HttpMethod.POST.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        RateLimitPolicy policy = resolvePolicy(request.getRequestURI());
        if (policy == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = resolveClientIp(request);
        String bucketKey = "rate_limit:" + policy.bucketName() + ":" + clientIp;
        long currentCount = incrementCounter(bucketKey);

        long remaining = Math.max(0L, policy.maxRequests() - currentCount);
        response.setHeader("X-RateLimit-Limit", String.valueOf(policy.maxRequests()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(remaining));

        if (currentCount > policy.maxRequests()) {
            log.warn("[RATE LIMIT] Blocked {} {} from IP={} (count={}/{}, window={}s)",
                    request.getMethod(), request.getRequestURI(), clientIp,
                    currentCount, policy.maxRequests(), windowSeconds);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(windowSeconds));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(
                    "{\"success\":false,\"code\":\"TOO_MANY_REQUESTS\",\"message\":\"Too many requests. Please try again later.\"}"
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private RateLimitPolicy resolvePolicy(String uri) {
        if (uri == null) {
            return null;
        }
        String normalized = uri.endsWith("/") && uri.length() > 1 ? uri.substring(0, uri.length() - 1) : uri;
        if ("/api/v1/auth/login".equals(normalized)) {
            return new RateLimitPolicy("auth_login", loginMaxRequests);
        }
        if ("/api/v1/auth/register".equals(normalized)) {
            return new RateLimitPolicy("auth_register", registerMaxRequests);
        }
        if ("/api/v1/public/upload".equals(normalized)) {
            return new RateLimitPolicy("public_upload", uploadMaxRequests);
        }
        return null;
    }

    private String resolveClientIp(HttpServletRequest request) {
        // With server.forward-headers-strategy=framework, ForwardedHeaderFilter resolves X-Forwarded-For safely into remoteAddr.
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : "unknown";
    }

    private long incrementCounter(String key) {
        StringRedisTemplate redisTemplate = redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.execute(
                        INCR_EXPIRE_SCRIPT,
                        Collections.singletonList(key),
                        String.valueOf(windowSeconds)
                );
                if (count != null) {
                    return count;
                }
            } catch (Exception ex) {
                log.debug("[RATE LIMIT] Redis unavailable for key={}, falling back to in-memory limiter: {}", key, ex.getMessage());
            }
        }
        return incrementLocalCounter(key);
    }

    private long incrementLocalCounter(String key) {
        long now = System.currentTimeMillis();
        long windowMillis = windowSeconds * 1000L;

        if (!localCounters.containsKey(key) && localCounters.size() >= maxLocalBuckets) {
            localCounters.entrySet().removeIf(e -> now >= e.getValue().expiresAtMillis);
            if (localCounters.size() >= maxLocalBuckets) {
                log.warn("[RATE LIMIT] In-memory fallback map reached hard cap ({}) with active buckets; clearing map to prevent OOM/O(N) degradation",
                        maxLocalBuckets);
                localCounters.clear();
            }
        }

        LocalWindow window = localCounters.compute(key, (k, existing) -> {
            if (existing == null || now >= existing.expiresAtMillis) {
                return new LocalWindow(now + windowMillis);
            }
            return existing;
        });
        return window.count.incrementAndGet();
    }

    int getLocalCounterSize() {
        return localCounters.size();
    }

    private record RateLimitPolicy(String bucketName, long maxRequests) {}

    private static final class LocalWindow {
        final long expiresAtMillis;
        final AtomicLong count = new AtomicLong(0L);

        LocalWindow(long expiresAtMillis) {
            this.expiresAtMillis = expiresAtMillis;
        }
    }
}
