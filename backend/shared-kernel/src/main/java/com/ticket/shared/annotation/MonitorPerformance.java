package com.ticket.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Pure-Java annotation đo độ trễ (Micrometer Timer) và phát cảnh báo slow-operation
 * cho các hot-path nghiệp vụ và scheduler.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MonitorPerformance {

    /** Tên metric chuẩn Micrometer/Prometheus (ví dụ: velobus.booking.hold_seats). */
    String metricName();

    /** Ngưỡng cảnh báo chậm (ms). Vượt ngưỡng sẽ ghi log.warn("[SLOW-OP] ..."). */
    long slowThresholdMs() default 500;
}
