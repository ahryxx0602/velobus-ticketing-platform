package com.ticket.partner.application.usecase;

import com.ticket.partner.application.dto.*;
import com.ticket.shared.dto.BulkActionResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface PartnerAdminService {
    OperatorResponse createOperatorByAdmin(RegisterOperatorCommand cmd, Long adminId);
    OperatorResponse updateOperatorByAdmin(Long operatorId, RegisterOperatorCommand cmd, Long adminId);
    void deleteOperatorByAdmin(Long operatorId, Long adminId);
    List<OperatorResponse> getTrashedOperators();
    void restoreOperatorByAdmin(Long operatorId);
    void hardDeleteOperatorByAdmin(Long operatorId);
    BulkActionResult bulkApproveOperators(List<Long> ids, Long adminId);
    BulkActionResult bulkRejectOperators(List<Long> ids, String reason, Long adminId);
    BulkActionResult bulkSuspendOperators(List<Long> ids, String reason, Long adminId);
    BulkActionResult bulkUpdateOperatorCommission(List<Long> ids, BigDecimal rate);
    BulkActionResult bulkSoftDeleteOperators(List<Long> ids, Long adminId);
    BulkActionResult bulkRestoreOperators(List<Long> ids);
    BulkActionResult bulkHardDeleteOperators(List<Long> ids);

    OperatorResponse approveOperator(Long operatorId, Long adminId);
    OperatorResponse rejectOperator(Long operatorId, String reason, Long adminId);
    OperatorResponse suspendOperator(Long operatorId, String reason, Long adminId);
    OperatorResponse updateCommissionRate(Long operatorId, BigDecimal rate);
    void updateGlobalCommissionRate(BigDecimal rate);
    void updateSystemSettings(Map<String, String> settings);
    WithdrawalResponse approveWithdrawal(Long withdrawalId, Long adminId, String note);
    WithdrawalResponse rejectWithdrawal(Long withdrawalId, Long adminId, String reason);
    BannerResponse approveBanner(Long bannerId, Long adminId);
    BannerResponse rejectBanner(Long bannerId, String reason, Long adminId);
    BannerResponse createPlatformBanner(BannerCommand cmd, Long adminId);
    BannerResponse updateBannerByAdmin(Long bannerId, BannerCommand cmd, Long adminId);
    void deleteBannerByAdmin(Long bannerId, Long adminId);
    List<BannerResponse> getTrashedBanners();
    void restoreBannerByAdmin(Long bannerId);
    void hardDeleteBannerByAdmin(Long bannerId);
    BulkActionResult bulkApproveBanners(List<Long> ids, Long adminId);
    BulkActionResult bulkRejectBanners(List<Long> ids, String reason, Long adminId);
    BulkActionResult bulkSoftDeleteBanners(List<Long> ids, Long adminId);
    BulkActionResult bulkRestoreBanners(List<Long> ids);
    BulkActionResult bulkHardDeleteBanners(List<Long> ids);
}
