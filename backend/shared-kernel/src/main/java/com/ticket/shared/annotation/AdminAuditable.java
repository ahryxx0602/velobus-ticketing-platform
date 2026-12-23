package com.ticket.shared.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Pure-Java annotation đánh dấu các thao tác quản trị / tài chính trọng yếu cần ghi
 * Audit Trail bền vững vào bảng admin_audit_logs (kể cả khi nghiệp vụ thất bại).
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminAuditable {

    /** Mã hành động chuẩn hóa (ví dụ: WITHDRAWAL_APPROVE, BOOKING_FORCE_REFUND). */
    String action();

    /** Loại tài nguyên đích (ví dụ: WITHDRAWAL, BOOKING, OPERATOR, USER, ROLE, PAYMENT, SETTINGS). */
    String resourceType();

    /** Biểu thức SpEL trích ID tài nguyên từ tham số hoặc #result (ví dụ: "#withdrawalId", "#result?.id"). */
    String resourceIdSpel() default "";

    /** Có ghi summary_json (đã whitelist & redact dữ liệu nhạy cảm) hay không. */
    boolean includeSummary() default true;

    /** Phạm vi actor cố định (ADMIN | OPERATOR | CUSTOMER); để rỗng để aspect tự suy luận theo URI/Role. */
    String scope() default "";
}
