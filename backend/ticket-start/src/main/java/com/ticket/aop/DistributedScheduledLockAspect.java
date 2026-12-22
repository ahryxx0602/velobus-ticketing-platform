package com.ticket.aop;

import com.ticket.shared.annotation.DistributedScheduledLock;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RBucket;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * AOP Aspect thực thi khóa phân tán Redis (Owner-Token Lease Lock: SETNX + TTL + Lua CAS)
 * cho các tác vụ @Scheduled khi chạy nhiều backend replica song song.
 *
 * Chính sách Fail-Closed: Nếu Redis lỗi khi acquire lock, bỏ qua chu kỳ chạy để tránh
 * xử lý trùng (double settlement / duplicate retry) trên nhiều instance.
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class DistributedScheduledLockAspect {

    private static final String LOCK_PREFIX = "lock:scheduler:";
    private static final String INSTANCE_ID = UUID.randomUUID().toString().substring(0, 8);

    private static final String LUA_CAS_DELETE =
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";

    private static final String LUA_CAS_PEXPIRE =
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], tonumber(ARGV[2])) else return 0 end";

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final ObjectProvider<MeterRegistry> meterRegistryProvider;
    private final boolean lockEnabled;

    public DistributedScheduledLockAspect(
            ObjectProvider<RedissonClient> redissonClientProvider,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            @Value("${app.scheduler.lock.enabled:true}") boolean lockEnabled) {
        this.redissonClientProvider = redissonClientProvider;
        this.meterRegistryProvider = meterRegistryProvider;
        this.lockEnabled = lockEnabled;
    }

    @Around("@annotation(lockAnnotation)")
    public Object aroundScheduled(ProceedingJoinPoint pjp, DistributedScheduledLock lockAnnotation) throws Throwable {
        if (!lockEnabled) {
            return pjp.proceed();
        }

        String rawKey = lockAnnotation.key();
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("@DistributedScheduledLock key must not be blank");
        }

        RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
        if (redissonClient == null) {
            log.error("[SCHEDULER-LOCK] RedissonClient unavailable for key='{}'. Fail-closed: skipping execution.", rawKey);
            incrementCounter("velobus.scheduler.lock.error", rawKey, "missing_client");
            return null;
        }

        String lockKey = LOCK_PREFIX + rawKey.trim();
        long leaseSeconds = Math.max(1L, lockAnnotation.leaseSeconds());
        long minHoldSeconds = Math.min(Math.max(0L, lockAnnotation.minHoldSeconds()), leaseSeconds);
        String ownerToken = INSTANCE_ID + ":" + UUID.randomUUID();

        boolean acquired;
        try {
            RBucket<String> bucket = redissonClient.getBucket(lockKey, StringCodec.INSTANCE);
            acquired = bucket.setIfAbsent(ownerToken, Duration.ofSeconds(leaseSeconds));
        } catch (RuntimeException ex) {
            log.error("[SCHEDULER-LOCK] Redis error while acquiring lock '{}': {}. Fail-closed: skipping execution.",
                    lockKey, ex.getMessage());
            incrementCounter("velobus.scheduler.lock.error", rawKey, "redis_acquire_error");
            return null;
        }

        if (!acquired) {
            log.debug("[SCHEDULER-LOCK] Lock '{}' is already held by another instance. Skipping cycle.", lockKey);
            incrementCounter("velobus.scheduler.lock.skipped", rawKey, "already_locked");
            return null;
        }

        long acquiredAtNanos = System.nanoTime();
        incrementCounter("velobus.scheduler.lock.acquired", rawKey, "ok");
        try {
            return pjp.proceed();
        } finally {
            releaseOrHoldLock(redissonClient, lockKey, rawKey, ownerToken, leaseSeconds, minHoldSeconds, acquiredAtNanos);
        }
    }

    private void releaseOrHoldLock(RedissonClient redissonClient,
                                   String lockKey,
                                   String rawKey,
                                   String ownerToken,
                                   long leaseSeconds,
                                   long minHoldSeconds,
                                   long acquiredAtNanos) {
        try {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - acquiredAtNanos);
            if (elapsedMs >= leaseSeconds * 1000L) {
                log.warn("[SCHEDULER-LOCK] Execution for lock '{}' exceeded leaseSeconds={}s (elapsed={}ms); lock may have expired mid-run.",
                        lockKey, leaseSeconds, elapsedMs);
                incrementCounter("velobus.scheduler.lock.lease_exceeded", rawKey, "lease_timeout");
            }
            long minHoldMs = minHoldSeconds * 1000L;
            if (minHoldMs > 0 && elapsedMs < minHoldMs) {
                long remainingMs = Math.max(500L, minHoldMs - elapsedMs);
                redissonClient.getScript(StringCodec.INSTANCE).eval(
                        RScript.Mode.READ_WRITE,
                        LUA_CAS_PEXPIRE,
                        RScript.ReturnType.INTEGER,
                        Collections.singletonList(lockKey),
                        ownerToken,
                        String.valueOf(remainingMs)
                );
            } else {
                redissonClient.getScript(StringCodec.INSTANCE).eval(
                        RScript.Mode.READ_WRITE,
                        LUA_CAS_DELETE,
                        RScript.ReturnType.INTEGER,
                        Collections.singletonList(lockKey),
                        ownerToken
                );
            }
        } catch (RuntimeException ex) {
            log.warn("[SCHEDULER-LOCK] Failed to release/trim lock '{}': {} (will expire via TTL)",
                    lockKey, ex.getMessage());
            incrementCounter("velobus.scheduler.lock.error", rawKey, "redis_release_error");
        }
    }

    private void incrementCounter(String metricName, String key, String reason) {
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry != null) {
            registry.counter(metricName, "lock", key, "reason", reason).increment();
        }
    }
}
