package com.ticket.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Pure-Java annotation đánh dấu các tác vụ định kỳ (@Scheduled) cần khóa phân tán Redis
 * (Owner-Token Lease Lock) để chỉ 1 replica thực thi trong cùng chu kỳ khi chạy đa instance.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DistributedScheduledLock {

    /** Tên khóa duy nhất cho scheduler (sẽ được gắn prefix lock:scheduler:). */
    String key();

    /** Thời gian giữ lease tối đa (giây) để tự giải phóng nếu node gặp sự cố. */
    long leaseSeconds() default 55;

    /**
     * Thời gian giữ tối thiểu (giây) sau khi chạy xong nhằm tránh clock-skew giữa các replica
     * khiến node khác chạy lặp ngay trong cùng cửa sổ thời gian.
     */
    long minHoldSeconds() default 0;
}
