package com.ticket.shared.tx;

import org.springframework.lang.Nullable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Chạy từng item của Bulk Action trong một transaction độc lập (REQUIRES_NEW)
 * để khi 1 item lỗi sẽ không đánh dấu rollback-only toàn bộ outer transaction (Partial Success).
 */
public final class IsolatedTxHelper {

    private IsolatedTxHelper() {}

    public static List<Long> uniqueIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> set = new LinkedHashSet<>();
        for (Long id : ids) {
            if (Objects.nonNull(id)) {
                set.add(id);
            }
        }
        return new ArrayList<>(set);
    }

    public static <T> T runInNewTransaction(@Nullable PlatformTransactionManager txManager, Supplier<T> action) {
        if (txManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(txManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> action.get());
    }

    public static void runInNewTransaction(@Nullable PlatformTransactionManager txManager, Runnable action) {
        runInNewTransaction(txManager, () -> {
            action.run();
            return null;
        });
    }
}
