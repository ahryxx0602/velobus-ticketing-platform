package com.ticket.aop;

import com.ticket.shared.annotation.MonitorPerformance;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * AOP Aspect đo độ trễ (Micrometer Timer -> Prometheus) và cảnh báo slow-operation.
 * Chạy ở lớp ngoài cùng (@Order = HIGHEST_PRECEDENCE + 10) để bao trọn thời gian lock + retry + transaction.
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class PerformanceMonitorAspect {

    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    @Around("@annotation(monitorPerformance)")
    public Object monitor(ProceedingJoinPoint pjp, MonitorPerformance monitorPerformance) throws Throwable {
        long startNanos = System.nanoTime();
        String outcome = "success";
        try {
            return pjp.proceed();
        } catch (Throwable ex) {
            outcome = "error";
            throw ex;
        } finally {
            long elapsedNanos = System.nanoTime() - startNanos;
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(elapsedNanos);
            String operation = pjp.getSignature().toShortString();

            MeterRegistry registry = meterRegistryProvider.getIfAvailable();
            if (registry != null && monitorPerformance.metricName() != null && !monitorPerformance.metricName().isBlank()) {
                Timer.builder(monitorPerformance.metricName())
                        .tag("operation", operation)
                        .tag("outcome", outcome)
                        .register(registry)
                        .record(elapsedNanos, TimeUnit.NANOSECONDS);
            }

            long thresholdMs = monitorPerformance.slowThresholdMs();
            if (thresholdMs > 0 && elapsedMs >= thresholdMs) {
                log.warn("[SLOW-OP] operation={} metric={} elapsedMs={} thresholdMs={} outcome={}",
                        operation, monitorPerformance.metricName(), elapsedMs, thresholdMs, outcome);
            }
        }
    }
}
