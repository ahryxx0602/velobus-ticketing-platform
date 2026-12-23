package com.ticket.shared.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ThreadLocal holder cho phép các Service nghiệp vụ nhạy cảm (hoa hồng, trạng thái, phân quyền RBAC)
 * ghi nhận dữ liệu trước/sau (before/after) để AdminAuditAspect lưu vào diff_json.
 */
public final class AuditDiffContext {

    public record DiffSnapshot(Map<String, Object> before, Map<String, Object> after) {}

    private static final ThreadLocal<DiffSnapshot> HOLDER = new ThreadLocal<>();

    private AuditDiffContext() {
    }

    public static void record(Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> safeBefore = before == null ? Collections.emptyMap() : new LinkedHashMap<>(before);
        Map<String, Object> safeAfter = after == null ? Collections.emptyMap() : new LinkedHashMap<>(after);
        HOLDER.set(new DiffSnapshot(safeBefore, safeAfter));
    }

    public static DiffSnapshot get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
