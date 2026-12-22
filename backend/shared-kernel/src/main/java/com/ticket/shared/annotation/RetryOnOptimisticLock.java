package com.ticket.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Pure-Java annotation kích hoạt tự động retry khi gặp OptimisticLockingFailureException.
 * Bắt buộc chạy bên ngoài @Transactional (không retry bên trong transaction cha đang active).
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RetryOnOptimisticLock {

    /** Tổng số lần thử tối đa (bao gồm lần chạy đầu tiên). */
    int maxAttempts() default 3;

    /** Thời gian chờ khởi điểm giữa các lần retry (ms). */
    long initialBackoffMs() default 30;

    /** Giới hạn thời gian chờ tối đa sau khi nhân exponential backoff + jitter (ms). */
    long maxBackoffMs() default 200;
}
