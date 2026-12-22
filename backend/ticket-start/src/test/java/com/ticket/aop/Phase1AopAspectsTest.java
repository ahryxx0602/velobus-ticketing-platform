package com.ticket.aop;

import com.ticket.shared.annotation.DistributedScheduledLock;
import com.ticket.shared.annotation.MonitorPerformance;
import com.ticket.shared.annotation.RetryOnOptimisticLock;
import com.ticket.shared.exception.BusinessException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RBucket;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Phase 1: AOP Aspects Unit Tests (Order, Distributed Lock, Optimistic Retry, Performance)")
class Phase1AopAspectsTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RBucket<Object> bucket;
    @Mock
    private RScript rScript;
    @Mock
    private ObjectProvider<RedissonClient> redissonProvider;
    @Mock
    private ObjectProvider<MeterRegistry> meterRegistryProvider;
    @Mock
    private ProceedingJoinPoint pjp;
    @Mock
    private MethodSignature signature;

    @AfterEach
    void tearDownTransactionState() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    @Test
    @DisplayName("Advice @Order follows strict hierarchy: Performance < DistributedLock < OptimisticRetry < Transactional")
    void verifyStrictAspectOrderHierarchy() {
        int perfOrder = PerformanceMonitorAspect.class.getAnnotation(Order.class).value();
        int lockOrder = DistributedScheduledLockAspect.class.getAnnotation(Order.class).value();
        int retryOrder = OptimisticLockRetryAspect.class.getAnnotation(Order.class).value();

        assertTrue(perfOrder < lockOrder, "PerformanceMonitorAspect must wrap DistributedScheduledLockAspect");
        assertTrue(lockOrder < retryOrder, "DistributedScheduledLockAspect must wrap OptimisticLockRetryAspect");
        assertTrue(retryOrder < Ordered.LOWEST_PRECEDENCE, "OptimisticLockRetryAspect must wrap @Transactional");
    }

    @Test
    @DisplayName("DistributedScheduledLockAspect acquires lock, executes target, and releases via Lua CAS delete")
    void distributedLock_whenAcquiredWithZeroMinHold_shouldProceedAndCasDelete() throws Throwable {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(meterRegistryProvider.getIfAvailable()).thenReturn(registry);
        when(redissonClient.getBucket("lock:scheduler:test-job", StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.setIfAbsent(anyString(), eq(Duration.ofSeconds(30)))).thenReturn(true);
        when(redissonClient.getScript(StringCodec.INSTANCE)).thenReturn(rScript);
        when(pjp.proceed()).thenReturn("ok");

        DistributedScheduledLockAspect aspect =
                new DistributedScheduledLockAspect(redissonProvider, meterRegistryProvider, true);

        Object result = aspect.aroundScheduled(pjp, lockAnnotation("test-job", 30, 0));

        assertEquals("ok", result);
        verify(pjp, times(1)).proceed();
        verify(rScript, times(1)).eval(
                eq(RScript.Mode.READ_WRITE),
                contains("del"),
                eq(RScript.ReturnType.INTEGER),
                eq(List.of("lock:scheduler:test-job")),
                anyString());
        assertEquals(1.0, registry.counter("velobus.scheduler.lock.acquired", "lock", "test-job", "reason", "ok").count());
    }

    @Test
    @DisplayName("DistributedScheduledLockAspect trims TTL via Lua CAS pexpire when finishing earlier than minHoldSeconds")
    void distributedLock_whenMinHoldConfigured_shouldTrimTtlInsteadOfImmediateDelete() throws Throwable {
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(meterRegistryProvider.getIfAvailable()).thenReturn(null);
        when(redissonClient.getBucket("lock:scheduler:hold-job", StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.setIfAbsent(anyString(), eq(Duration.ofSeconds(55)))).thenReturn(true);
        when(redissonClient.getScript(StringCodec.INSTANCE)).thenReturn(rScript);
        when(pjp.proceed()).thenReturn("done");

        DistributedScheduledLockAspect aspect =
                new DistributedScheduledLockAspect(redissonProvider, meterRegistryProvider, true);

        aspect.aroundScheduled(pjp, lockAnnotation("hold-job", 55, 10));

        verify(rScript, times(1)).eval(
                eq(RScript.Mode.READ_WRITE),
                contains("pexpire"),
                eq(RScript.ReturnType.INTEGER),
                eq(List.of("lock:scheduler:hold-job")),
                anyString(),
                anyString());
    }

    @Test
    @DisplayName("DistributedScheduledLockAspect skips execution when another replica holds lock or Redis fails (fail-closed)")
    void distributedLock_whenAlreadyLockedOrRedisError_shouldFailClosedAndSkip() throws Throwable {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(meterRegistryProvider.getIfAvailable()).thenReturn(registry);
        when(redissonClient.getBucket("lock:scheduler:busy-job", StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.setIfAbsent(anyString(), any(Duration.class)))
                .thenReturn(false)
                .thenThrow(new RuntimeException("Redis connection refused"));

        DistributedScheduledLockAspect aspect =
                new DistributedScheduledLockAspect(redissonProvider, meterRegistryProvider, true);

        assertNull(aspect.aroundScheduled(pjp, lockAnnotation("busy-job", 25, 0)));
        assertNull(aspect.aroundScheduled(pjp, lockAnnotation("busy-job", 25, 0)));

        verify(pjp, never()).proceed();
        assertEquals(1.0, registry.counter("velobus.scheduler.lock.skipped", "lock", "busy-job", "reason", "already_locked").count());
        assertEquals(1.0, registry.counter("velobus.scheduler.lock.error", "lock", "busy-job", "reason", "redis_acquire_error").count());
    }

    @Test
    @DisplayName("DistributedScheduledLockAspect bypasses Redis when lockEnabled=false")
    void distributedLock_whenDisabled_shouldProceedDirectly() throws Throwable {
        when(pjp.proceed()).thenReturn("bypassed");
        DistributedScheduledLockAspect aspect =
                new DistributedScheduledLockAspect(redissonProvider, meterRegistryProvider, false);

        assertEquals("bypassed", aspect.aroundScheduled(pjp, lockAnnotation("any-job", 30, 0)));
        verify(redissonProvider, never()).getIfAvailable();
    }

    @Test
    @DisplayName("OptimisticLockRetryAspect retries transient OptimisticLockingFailureException and succeeds")
    void optimisticRetry_whenTransientConflict_shouldRetryAndSucceed() throws Throwable {
        AtomicInteger calls = new AtomicInteger(0);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.toShortString()).thenReturn("PartnerListener.onBookingRefunded(..)");
        when(pjp.proceed()).thenAnswer(inv -> {
            if (calls.incrementAndGet() < 3) {
                throw new OptimisticLockingFailureException("Version mismatch");
            }
            return "recovered";
        });

        OptimisticLockRetryAspect aspect = new OptimisticLockRetryAspect();
        Object res = aspect.retryOnOptimisticLock(pjp, retryAnnotation(3, 1, 5));

        assertEquals("recovered", res);
        assertEquals(3, calls.get());
    }

    @Test
    @DisplayName("OptimisticLockRetryAspect never retries BusinessException or when inside an active outer transaction")
    void optimisticRetry_shouldNotRetryBusinessExceptionOrActiveTransaction() throws Throwable {
        OptimisticLockRetryAspect aspect = new OptimisticLockRetryAspect();

        when(pjp.proceed()).thenThrow(new BusinessException("INSUFFICIENT_BALANCE", "Not enough funds"));
        assertThrows(BusinessException.class, () -> aspect.retryOnOptimisticLock(pjp, retryAnnotation(3, 1, 5)));
        verify(pjp, times(1)).proceed();

        reset(pjp);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.toShortString()).thenReturn("Nested.method()");
        when(signature.getMethod()).thenReturn(DummyTarget.class.getMethod("requiredTxMethod"));
        when(pjp.getTarget()).thenReturn(new DummyTarget());
        when(pjp.proceed()).thenThrow(new OptimisticLockingFailureException("Nested conflict"));
        TransactionSynchronizationManager.setActualTransactionActive(true);

        assertThrows(OptimisticLockingFailureException.class, () -> aspect.retryOnOptimisticLock(pjp, retryAnnotation(3, 1, 5)));
        verify(pjp, times(1)).proceed();
    }

    @Test
    @DisplayName("REV-02: OptimisticLockRetryAspect DOES retry when outer transaction is active but target uses REQUIRES_NEW")
    void optimisticRetry_whenOuterTxActiveWithRequiresNew_shouldRetry() throws Throwable {
        OptimisticLockRetryAspect aspect = new OptimisticLockRetryAspect();
        AtomicInteger calls = new AtomicInteger(0);

        when(pjp.getSignature()).thenReturn(signature);
        when(signature.toShortString()).thenReturn("PartnerPaymentEventListener.onBookingRefunded(..)");
        when(signature.getMethod()).thenReturn(DummyTarget.class.getMethod("requiresNewTxMethod"));
        when(pjp.getTarget()).thenReturn(new DummyTarget());
        when(pjp.proceed()).thenAnswer(inv -> {
            if (calls.incrementAndGet() < 2) {
                throw new OptimisticLockingFailureException("Wallet version conflict");
            }
            return "credited";
        });

        TransactionSynchronizationManager.setActualTransactionActive(true);
        Object result = aspect.retryOnOptimisticLock(pjp, retryAnnotation(3, 1, 5));

        assertEquals("credited", result);
        assertEquals(2, calls.get());
    }

    static class DummyTarget {
        @Transactional
        public void requiredTxMethod() {}

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void requiresNewTxMethod() {}
    }

    @Test
    @DisplayName("PerformanceMonitorAspect records Micrometer timer for both success and error outcomes")
    void performanceMonitor_shouldRecordSuccessAndErrorTimers() throws Throwable {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(meterRegistryProvider.getIfAvailable()).thenReturn(registry);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.toShortString()).thenReturn("BookingCommand.execute(..)");

        PerformanceMonitorAspect aspect = new PerformanceMonitorAspect(meterRegistryProvider);

        when(pjp.proceed()).thenReturn("ok");
        assertEquals("ok", aspect.monitor(pjp, monitorAnnotation("velobus.test.op", 500)));

        when(pjp.proceed()).thenThrow(new IllegalStateException("boom"));
        assertThrows(IllegalStateException.class, () -> aspect.monitor(pjp, monitorAnnotation("velobus.test.op", 500)));

        Timer okTimer = registry.find("velobus.test.op").tag("outcome", "success").timer();
        Timer errTimer = registry.find("velobus.test.op").tag("outcome", "error").timer();
        assertNotNull(okTimer);
        assertNotNull(errTimer);
        assertEquals(1L, okTimer.count());
        assertEquals(1L, errTimer.count());
    }

    @Test
    @DisplayName("ISSUE-004: DistributedScheduledLockAspect renews lease via Lua CAS pexpire heartbeat during long execution")
    void distributedLock_whenLongRunning_shouldRenewLeaseViaHeartbeatAndCasDelete() throws Throwable {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(meterRegistryProvider.getIfAvailable()).thenReturn(registry);
        when(redissonClient.getBucket("lock:scheduler:long-job", StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.setIfAbsent(anyString(), eq(Duration.ofSeconds(1)))).thenReturn(true);
        when(redissonClient.getScript(StringCodec.INSTANCE)).thenReturn(rScript);
        when(rScript.eval(eq(RScript.Mode.READ_WRITE), contains("pexpire"), eq(RScript.ReturnType.INTEGER), anyList(), any(), any()))
                .thenReturn(1L);
        when(pjp.proceed()).thenAnswer(inv -> {
            Thread.sleep(550L);
            return "finished";
        });

        DistributedScheduledLockAspect aspect =
                new DistributedScheduledLockAspect(redissonProvider, meterRegistryProvider, true);

        Object result = aspect.aroundScheduled(pjp, lockAnnotation("long-job", 1, 0));

        assertEquals("finished", result);
        verify(rScript, atLeastOnce()).eval(
                eq(RScript.Mode.READ_WRITE),
                contains("pexpire"),
                eq(RScript.ReturnType.INTEGER),
                eq(List.of("lock:scheduler:long-job")),
                anyString(),
                eq("1000"));
        verify(rScript, times(1)).eval(
                eq(RScript.Mode.READ_WRITE),
                contains("del"),
                eq(RScript.ReturnType.INTEGER),
                eq(List.of("lock:scheduler:long-job")),
                anyString());
        assertTrue(registry.counter("velobus.scheduler.lock.heartbeat.renewed", "lock", "long-job", "reason", "ok").count() >= 1.0);
    }

    private DistributedScheduledLock lockAnnotation(String key, long leaseSeconds, long minHoldSeconds) {
        return new DistributedScheduledLock() {
            @Override public Class<DistributedScheduledLock> annotationType() { return DistributedScheduledLock.class; }
            @Override public String key() { return key; }
            @Override public long leaseSeconds() { return leaseSeconds; }
            @Override public long minHoldSeconds() { return minHoldSeconds; }
        };
    }

    private RetryOnOptimisticLock retryAnnotation(int maxAttempts, long initialBackoffMs, long maxBackoffMs) {
        return new RetryOnOptimisticLock() {
            @Override public Class<RetryOnOptimisticLock> annotationType() { return RetryOnOptimisticLock.class; }
            @Override public int maxAttempts() { return maxAttempts; }
            @Override public long initialBackoffMs() { return initialBackoffMs; }
            @Override public long maxBackoffMs() { return maxBackoffMs; }
        };
    }

    private MonitorPerformance monitorAnnotation(String metricName, long slowThresholdMs) {
        return new MonitorPerformance() {
            @Override public Class<MonitorPerformance> annotationType() { return MonitorPerformance.class; }
            @Override public String metricName() { return metricName; }
            @Override public long slowThresholdMs() { return slowThresholdMs; }
        };
    }
}
