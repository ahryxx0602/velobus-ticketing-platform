package com.ticket.shared.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả chuẩn hóa cho các thao tác hàng loạt (Bulk Actions) theo cơ chế Partial Success.
 */
public class BulkActionResult {

    public record FailedItem(Long id, String reason) {}

    private int totalRequested;
    private int successCount;
    private int failureCount;
    private List<Long> succeededIds = new ArrayList<>();
    private List<FailedItem> failedItems = new ArrayList<>();

    public BulkActionResult() {}

    public BulkActionResult(int totalRequested) {
        this.totalRequested = totalRequested;
    }

    public void addSuccess(Long id) {
        this.succeededIds.add(id);
        this.successCount = this.succeededIds.size();
    }

    public void addFailure(Long id, String reason) {
        this.failedItems.add(new FailedItem(id, reason));
        this.failureCount = this.failedItems.size();
    }

    public int getTotalRequested() {
        return totalRequested;
    }

    public void setTotalRequested(int totalRequested) {
        this.totalRequested = totalRequested;
    }

    public int getSuccessCount() {
        return successCount;
    }

    public int getFailureCount() {
        return failureCount;
    }

    public List<Long> getSucceededIds() {
        return succeededIds;
    }

    public List<FailedItem> getFailedItems() {
        return failedItems;
    }
}
