package com.ticket.batch.reconciliation;

import org.springframework.batch.core.step.skip.SkipLimitExceededException;
import org.springframework.batch.core.step.skip.SkipPolicy;
import org.springframework.batch.item.file.FlatFileParseException;

/**
 * SkipPolicy cho file CSV sao kê VNPay: chỉ cho phép bỏ qua lỗi định dạng dòng CSV
 * (FlatFileParseException) tối đa 50 dòng; vượt ngưỡng sẽ fail job để tránh xử lý nhầm file rác.
 */
public class VnpayCsvSkipPolicy implements SkipPolicy {

    public static final int DEFAULT_SKIP_LIMIT = 50;

    private final int skipLimit;

    public VnpayCsvSkipPolicy() {
        this(DEFAULT_SKIP_LIMIT);
    }

    public VnpayCsvSkipPolicy(int skipLimit) {
        this.skipLimit = skipLimit;
    }

    @Override
    public boolean shouldSkip(Throwable t, long skipCount) throws SkipLimitExceededException {
        if (t instanceof FlatFileParseException) {
            if (skipCount < skipLimit) {
                return true;
            }
            throw new SkipLimitExceededException(skipLimit, t);
        }
        return false;
    }
}
