package com.ticket.partner.application.service;

import com.ticket.partner.application.dto.*;
import com.ticket.partner.application.usecase.PartnerAdminService;
import com.ticket.partner.application.usecase.PartnerSoftDeletePort;
import com.ticket.partner.domain.model.*;
import com.ticket.partner.domain.port.*;
import com.ticket.shared.dto.BulkActionResult;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.security.SuperAdminGuard;
import com.ticket.shared.tx.IsolatedTxHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerAdminServiceImpl implements PartnerAdminService {

    public static final String SETTING_COMMISSION_DEFAULT = "COMMISSION_RATE_DEFAULT";
    public static final String SETTING_PLATFORM_NAME = "PLATFORM_NAME";
    public static final String SETTING_SUPPORT_HOTLINE = "SUPPORT_HOTLINE";
    public static final String SETTING_SEAT_HOLD_TTL_MINUTES = "SEAT_HOLD_TTL_MINUTES";
    public static final String SETTING_TURNAROUND_BUFFER_MINUTES = "TURNAROUND_BUFFER_MINUTES";
    public static final String SETTING_ESCROW_SETTLEMENT_DELAY_HOURS = "ESCROW_SETTLEMENT_DELAY_HOURS";

    private final BusOperatorRepository operatorRepository;
    private final OperatorWalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WithdrawalRequestRepository withdrawalRepository;
    private final BannerRepository bannerRepository;
    private final SystemSettingRepository systemSettingRepository;
    private final PartnerIdentityPort partnerIdentityPort;

    @Autowired(required = false)
    private PartnerSoftDeletePort softDeletePort;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_CREATE", resourceType = "OPERATOR", resourceIdSpel = "#result?.id")
    public OperatorResponse createOperatorByAdmin(RegisterOperatorCommand cmd, Long adminId) {
        if (cmd == null) {
            throw new BusinessException("INVALID_OPERATOR_DATA", "Operator data is required");
        }
        String brandName = cmd.getBrandName() != null && !cmd.getBrandName().isBlank()
                ? cmd.getBrandName().trim()
                : (cmd.getBusinessName() != null ? cmd.getBusinessName().trim() : null);
        if (brandName == null || brandName.isBlank()) {
            throw new BusinessException("INVALID_OPERATOR_DATA", "Tên thương hiệu nhà xe là bắt buộc");
        }
        String businessName = cmd.getBusinessName() != null && !cmd.getBusinessName().isBlank()
                ? cmd.getBusinessName().trim()
                : brandName;
        String taxCode = cmd.getTaxCode() != null && !cmd.getTaxCode().isBlank()
                ? cmd.getTaxCode().trim()
                : "TAX-" + java.util.UUID.randomUUID().toString().substring(0, 12).toUpperCase();

        if (operatorRepository.existsByTaxCode(taxCode)) {
            throw new BusinessException("TAX_CODE_EXISTS", "Mã số thuế đối tác đã tồn tại: " + taxCode);
        }

        String contactPhone = cmd.getContactPhone() != null && !cmd.getContactPhone().isBlank()
                ? cmd.getContactPhone().trim()
                : "0900000000";
        String contactEmail = cmd.getContactEmail() != null && !cmd.getContactEmail().isBlank()
                ? cmd.getContactEmail().trim()
                : "partner@velobus.vn";

        // BE-HIGH-02: Link to verified real userId (granting ROLE_OPERATOR) or provision a real ROLE_OPERATOR user
        Long resolvedUserId;
        boolean linkExistingUser = cmd.getUserId() != null;
        if (linkExistingUser) {
            if (!partnerIdentityPort.existsUserById(cmd.getUserId())) {
                throw new BusinessException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng với ID: " + cmd.getUserId());
            }
            if (operatorRepository.findByUserId(cmd.getUserId()).isPresent()) {
                throw new BusinessException("OPERATOR_ALREADY_EXISTS", "Tài khoản người dùng đã được liên kết với một nhà xe khác");
            }
            resolvedUserId = cmd.getUserId();
        } else {
            resolvedUserId = partnerIdentityPort.provisionOperatorUser(taxCode, contactEmail, brandName, contactPhone);
            if (resolvedUserId == null) {
                throw new BusinessException("OPERATOR_USER_PROVISION_FAILED", "Không thể khởi tạo tài khoản người dùng cho nhà xe");
            }
        }

        BusOperator operator = BusOperator.builder()
                .userId(resolvedUserId)
                .businessName(businessName)
                .brandName(brandName)
                .taxCode(taxCode)
                .contactPhone(contactPhone)
                .contactEmail(contactEmail)
                .logoUrl(cmd.getLogoUrl())
                .description(cmd.getDescription())
                .status(OperatorStatus.ACTIVE)
                .build();
        BusOperator saved = operatorRepository.save(operator);

        OperatorWallet wallet = OperatorWallet.builder()
                .operatorId(saved.getId())
                .availableBalance(BigDecimal.ZERO)
                .pendingSettlementBalance(BigDecimal.ZERO)
                .lockedBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .currency("VND")
                .build();
        walletRepository.save(wallet);

        if (linkExistingUser) {
            partnerIdentityPort.grantOperatorRole(resolvedUserId);
        }

        log.info("Admin ID={} created operator ID={} ({}) linked to real userId={}", adminId, saved.getId(), saved.getBrandName(), resolvedUserId);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_UPDATE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public OperatorResponse updateOperatorByAdmin(Long operatorId, RegisterOperatorCommand cmd, Long adminId) {
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));

        if (cmd.getBusinessName() != null && !cmd.getBusinessName().isBlank()) {
            operator.setBusinessName(cmd.getBusinessName().trim());
        }
        if (cmd.getTaxCode() != null && !cmd.getTaxCode().isBlank()) {
            String newTaxCode = cmd.getTaxCode().trim();
            if (!newTaxCode.equalsIgnoreCase(operator.getTaxCode()) && operatorRepository.existsByTaxCode(newTaxCode)) {
                throw new BusinessException("TAX_CODE_EXISTS", "Mã số thuế đối tác đã tồn tại: " + newTaxCode);
            }
            operator.setTaxCode(newTaxCode);
        }
        operator.updateProfile(
                cmd.getBrandName(),
                cmd.getContactPhone(),
                cmd.getContactEmail(),
                cmd.getLogoUrl(),
                cmd.getDescription()
        );
        BusOperator saved = operatorRepository.save(operator);
        log.info("Admin ID={} updated operator ID={}", adminId, operatorId);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_DELETE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public void deleteOperatorByAdmin(Long operatorId, Long adminId) {
        if (softDeletePort != null) {
            softDeletePort.softDeleteOperator(operatorId, adminId);
            log.info("Admin ID={} soft-deleted operator ID={}", adminId, operatorId);
            return;
        }
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));
        try {
            operatorRepository.deleteById(operator.getId());
            log.info("Admin ID={} deleted operator ID={}", adminId, operatorId);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("OPERATOR_HAS_LINKED_DATA",
                    "Nhà xe '" + operator.getBrandName() + "' đang có đội xe, ví ký quỹ hoặc chuyến xe liên kết. Vui lòng sử dụng chức năng 'Đình chỉ' thay vì xóa cứng.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<OperatorResponse> getTrashedOperators() {
        return softDeletePort != null ? softDeletePort.getTrashedOperators() : List.of();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_RESTORE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public void restoreOperatorByAdmin(Long operatorId) {
        if (softDeletePort == null) throw new BusinessException("UNSUPPORTED", "Soft delete port unavailable");
        softDeletePort.restoreOperator(operatorId);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_HARD_DELETE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public void hardDeleteOperatorByAdmin(Long operatorId) {
        SuperAdminGuard.requireSuperAdmin();
        if (softDeletePort == null) throw new BusinessException("UNSUPPORTED", "Soft delete port unavailable");
        softDeletePort.hardDeleteOperator(operatorId);
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_APPROVE", resourceType = "OPERATOR")
    public BulkActionResult bulkApproveOperators(List<Long> ids, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> approveOperator(id, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_REJECT", resourceType = "OPERATOR")
    public BulkActionResult bulkRejectOperators(List<Long> ids, String reason, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> rejectOperator(id, reason, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_SUSPEND", resourceType = "OPERATOR")
    public BulkActionResult bulkSuspendOperators(List<Long> ids, String reason, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> suspendOperator(id, reason, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_COMMISSION", resourceType = "OPERATOR")
    public BulkActionResult bulkUpdateOperatorCommission(List<Long> ids, BigDecimal rate) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> updateCommissionRate(id, rate)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_SOFT_DELETE", resourceType = "OPERATOR")
    public BulkActionResult bulkSoftDeleteOperators(List<Long> ids, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> deleteOperatorByAdmin(id, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_RESTORE", resourceType = "OPERATOR")
    public BulkActionResult bulkRestoreOperators(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> restoreOperatorByAdmin(id)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_BULK_HARD_DELETE", resourceType = "OPERATOR")
    public BulkActionResult bulkHardDeleteOperators(List<Long> ids) {
        SuperAdminGuard.requireSuperAdmin();
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> hardDeleteOperatorByAdmin(id)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_APPROVE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public OperatorResponse approveOperator(Long operatorId, Long adminId) {
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));

        String prevStatus = operator.getStatus() != null ? operator.getStatus().name() : null;
        operator.activate();
        BusOperator saved = operatorRepository.save(operator);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("status", String.valueOf(prevStatus)),
                java.util.Map.of("status", saved.getStatus().name())
        );

        // Cấp quyền ROLE_OPERATOR cho user
        partnerIdentityPort.grantOperatorRole(operator.getUserId());

        log.info("Admin ID={} approved operator ID={}, User ID={}", adminId, operatorId, operator.getUserId());
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_REJECT", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public OperatorResponse rejectOperator(Long operatorId, String reason, Long adminId) {
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));

        String prevStatus = operator.getStatus() != null ? operator.getStatus().name() : null;
        operator.reject(reason);
        BusOperator saved = operatorRepository.save(operator);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("status", String.valueOf(prevStatus)),
                java.util.Map.of("status", saved.getStatus().name(), "reason", String.valueOf(reason))
        );
        log.info("Admin ID={} rejected operator ID={}, reason: {}", adminId, operatorId, reason);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_SUSPEND", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public OperatorResponse suspendOperator(Long operatorId, String reason, Long adminId) {
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));

        String prevStatus = operator.getStatus() != null ? operator.getStatus().name() : null;
        operator.suspend(reason);
        BusOperator saved = operatorRepository.save(operator);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("status", String.valueOf(prevStatus)),
                java.util.Map.of("status", saved.getStatus().name(), "reason", String.valueOf(reason))
        );
        log.warn("Admin ID={} suspended operator ID={}, reason: {}", adminId, operatorId, reason);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "OPERATOR_COMMISSION_UPDATE", resourceType = "OPERATOR", resourceIdSpel = "#operatorId")
    public OperatorResponse updateCommissionRate(Long operatorId, BigDecimal rate) {
        BusOperator operator = operatorRepository.findById(operatorId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator not found: " + operatorId));

        String prevRate = operator.getCommissionRate() != null ? operator.getCommissionRate().toPlainString() : "DEFAULT";
        operator.updateCommissionRate(rate);
        BusOperator saved = operatorRepository.save(operator);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("commissionRate", prevRate),
                java.util.Map.of("commissionRate", saved.getCommissionRate() != null ? saved.getCommissionRate().toPlainString() : "DEFAULT")
        );
        log.info("Updated custom commission rate for operator ID={} to {}%", operatorId, rate);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "GLOBAL_COMMISSION_UPDATE", resourceType = "SETTINGS", resourceIdSpel = "'COMMISSION_RATE_DEFAULT'")
    public void updateGlobalCommissionRate(BigDecimal rate) {
        if (rate == null || rate.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("INVALID_COMMISSION_RATE", "Global commission rate must be between 0% and 100%");
        }
        SystemSetting setting = systemSettingRepository.findByKey(SETTING_COMMISSION_DEFAULT)
                .orElseGet(() -> SystemSetting.builder().settingKey(SETTING_COMMISSION_DEFAULT).build());
        String prevVal = setting.getSettingValue() != null ? setting.getSettingValue() : "10.0";

        setting.setSettingValue(rate.toPlainString());
        setting.setDescription("Global marketplace default commission rate (%)");
        systemSettingRepository.save(setting);
        com.ticket.shared.audit.AuditDiffContext.record(
                java.util.Map.of("globalCommissionRate", prevVal),
                java.util.Map.of("globalCommissionRate", rate.toPlainString())
        );
        log.info("Updated global commission rate to {}%", rate);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "SYSTEM_SETTINGS_UPDATE", resourceType = "SETTINGS", resourceIdSpel = "'GLOBAL_SETTINGS'")
    public void updateSystemSettings(Map<String, String> settings) {
        if (settings == null || settings.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> entry : settings.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            if (key == null || val == null) {
                continue;
            }
            if ("defaultCommissionRate".equalsIgnoreCase(key) || SETTING_COMMISSION_DEFAULT.equalsIgnoreCase(key)) {
                try {
                    updateGlobalCommissionRate(new BigDecimal(val.trim()));
                } catch (NumberFormatException ex) {
                    throw new BusinessException("INVALID_COMMISSION_RATE", "Tỷ lệ hoa hồng toàn sàn không hợp lệ: " + val);
                }
            } else {
                String dbKey = switch (key) {
                    case "platformName" -> SETTING_PLATFORM_NAME;
                    case "supportHotline" -> SETTING_SUPPORT_HOTLINE;
                    case "seatHoldTtlMinutes" -> SETTING_SEAT_HOLD_TTL_MINUTES;
                    case "turnaroundBufferMinutes" -> SETTING_TURNAROUND_BUFFER_MINUTES;
                    case "escrowSettlementDelayHours" -> SETTING_ESCROW_SETTLEMENT_DELAY_HOURS;
                    default -> key.trim().toUpperCase();
                };
                SystemSetting setting = systemSettingRepository.findByKey(dbKey)
                        .orElseGet(() -> SystemSetting.builder().settingKey(dbKey).build());
                setting.setSettingValue(val.trim());
                setting.setDescription("Updated via Admin System Settings");
                systemSettingRepository.save(setting);
            }
        }
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "WITHDRAWAL_APPROVE", resourceType = "WITHDRAWAL", resourceIdSpel = "#withdrawalId")
    public WithdrawalResponse approveWithdrawal(Long withdrawalId, Long adminId, String note) {
        // BE-HIGH-01: Acquire pessimistic locks on both withdrawal request and operator wallet
        WithdrawalRequest request = withdrawalRepository.findByIdForUpdate(withdrawalId)
                .orElseThrow(() -> new BusinessException("WITHDRAWAL_NOT_FOUND", "Withdrawal request not found: " + withdrawalId));

        OperatorWallet wallet = walletRepository.findByOperatorIdForUpdate(request.getOperatorId())
                .orElseThrow(() -> new BusinessException("WALLET_NOT_FOUND", "Operator wallet not found"));

        BigDecimal balanceBefore = wallet.getAvailableBalance();
        request.approve(adminId, note);
        wallet.debitLocked(request.getAmount());

        withdrawalRepository.save(request);
        walletRepository.save(wallet);

        WalletTransaction tx = WalletTransaction.builder()
                .walletId(wallet.getId())
                .operatorId(request.getOperatorId())
                .transactionType(WalletTransactionType.WITHDRAWAL_PAYOUT)
                .netAmount(request.getAmount().negate())
                .balanceBefore(balanceBefore)
                .balanceAfter(wallet.getAvailableBalance())
                .description("Approved withdrawal #" + request.getId() + ". Note: " + (note != null ? note : "None"))
                .build();
        transactionRepository.save(tx);

        log.info("Admin ID={} approved withdrawal #{} for operator ID={}", adminId, withdrawalId, request.getOperatorId());
        return PartnerMapper.toResponse(request);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "WITHDRAWAL_REJECT", resourceType = "WITHDRAWAL", resourceIdSpel = "#withdrawalId")
    public WithdrawalResponse rejectWithdrawal(Long withdrawalId, Long adminId, String reason) {
        // BE-HIGH-01: Acquire pessimistic locks on both withdrawal request and operator wallet
        WithdrawalRequest request = withdrawalRepository.findByIdForUpdate(withdrawalId)
                .orElseThrow(() -> new BusinessException("WITHDRAWAL_NOT_FOUND", "Withdrawal request not found: " + withdrawalId));

        OperatorWallet wallet = walletRepository.findByOperatorIdForUpdate(request.getOperatorId())
                .orElseThrow(() -> new BusinessException("WALLET_NOT_FOUND", "Operator wallet not found"));

        BigDecimal balanceBefore = wallet.getAvailableBalance();
        request.reject(adminId, reason);
        wallet.releaseLocked(request.getAmount());

        withdrawalRepository.save(request);
        walletRepository.save(wallet);

        WalletTransaction tx = WalletTransaction.builder()
                .walletId(wallet.getId())
                .operatorId(request.getOperatorId())
                .transactionType(WalletTransactionType.WITHDRAWAL_REFUND)
                .netAmount(request.getAmount())
                .balanceBefore(balanceBefore)
                .balanceAfter(wallet.getAvailableBalance())
                .description("Rejected withdrawal #" + request.getId() + ". Reason: " + (reason != null ? reason : "None"))
                .build();
        transactionRepository.save(tx);

        log.info("Admin ID={} rejected withdrawal #{} for operator ID={}", adminId, withdrawalId, request.getOperatorId());
        return PartnerMapper.toResponse(request);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_APPROVE", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public BannerResponse approveBanner(Long bannerId, Long adminId) {
        Banner banner = bannerRepository.findById(bannerId)
                .orElseThrow(() -> new BusinessException("BANNER_NOT_FOUND", "Banner not found: " + bannerId));

        banner.approve();
        Banner saved = bannerRepository.save(banner);
        log.info("Admin ID={} approved banner ID={}", adminId, bannerId);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_REJECT", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public BannerResponse rejectBanner(Long bannerId, String reason, Long adminId) {
        Banner banner = bannerRepository.findById(bannerId)
                .orElseThrow(() -> new BusinessException("BANNER_NOT_FOUND", "Banner not found: " + bannerId));

        banner.reject(reason);
        Banner saved = bannerRepository.save(banner);
        log.info("Admin ID={} rejected banner ID={}, reason: {}", adminId, bannerId, reason);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_CREATE", resourceType = "BANNER", resourceIdSpel = "#result?.id")
    public BannerResponse createPlatformBanner(BannerCommand cmd, Long adminId) {
        Banner banner = Banner.builder()
                .operatorId(null) // platform banner
                .title(cmd.getTitle())
                .imageUrl(cmd.getImageUrl())
                .targetUrl(cmd.getTargetUrl())
                .position(cmd.getPosition() != null ? cmd.getPosition() : BannerPosition.HOMEPAGE_HERO)
                .startDate(cmd.getStartDate() != null ? cmd.getStartDate() : java.time.LocalDateTime.now().minusDays(1))
                .endDate(cmd.getEndDate() != null ? cmd.getEndDate() : java.time.LocalDateTime.now().plusMonths(3))
                .priority(cmd.getPriority() != null ? cmd.getPriority() : 0)
                .status(BannerStatus.ACTIVE) // platform banner active ngay lập tức
                .build();
        banner.validate();

        Banner saved = bannerRepository.save(banner);
        log.info("Admin ID={} created platform banner ID={}", adminId, saved.getId());
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_UPDATE", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public BannerResponse updateBannerByAdmin(Long bannerId, BannerCommand cmd, Long adminId) {
        Banner banner = bannerRepository.findById(bannerId)
                .orElseThrow(() -> new BusinessException("BANNER_NOT_FOUND", "Banner not found: " + bannerId));

        if (cmd.getTitle() != null && !cmd.getTitle().isBlank()) {
            banner.setTitle(cmd.getTitle().trim());
        }
        if (cmd.getImageUrl() != null && !cmd.getImageUrl().isBlank()) {
            banner.setImageUrl(cmd.getImageUrl().trim());
        }
        if (cmd.getTargetUrl() != null) {
            banner.setTargetUrl(cmd.getTargetUrl().trim());
        }
        if (cmd.getPosition() != null) {
            banner.setPosition(cmd.getPosition());
        }
        if (cmd.getStartDate() != null) {
            banner.setStartDate(cmd.getStartDate());
        }
        if (cmd.getEndDate() != null) {
            banner.setEndDate(cmd.getEndDate());
        }
        if (cmd.getPriority() != null) {
            banner.setPriority(cmd.getPriority());
        }
        banner.validate();

        Banner saved = bannerRepository.save(banner);
        log.info("Admin ID={} updated banner ID={}", adminId, bannerId);
        return PartnerMapper.toResponse(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_DELETE", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public void deleteBannerByAdmin(Long bannerId, Long adminId) {
        if (softDeletePort != null) {
            softDeletePort.softDeleteBanner(bannerId, adminId);
            log.info("Admin ID={} soft-deleted banner ID={}", adminId, bannerId);
            return;
        }
        Banner banner = bannerRepository.findById(bannerId)
                .orElseThrow(() -> new BusinessException("BANNER_NOT_FOUND", "Banner not found: " + bannerId));
        bannerRepository.deleteById(banner.getId());
        log.info("Admin ID={} deleted banner ID={}", adminId, bannerId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getTrashedBanners() {
        return softDeletePort != null ? softDeletePort.getTrashedBanners() : List.of();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_RESTORE", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public void restoreBannerByAdmin(Long bannerId) {
        if (softDeletePort == null) throw new BusinessException("UNSUPPORTED", "Soft delete port unavailable");
        softDeletePort.restoreBanner(bannerId);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_HARD_DELETE", resourceType = "BANNER", resourceIdSpel = "#bannerId")
    public void hardDeleteBannerByAdmin(Long bannerId) {
        SuperAdminGuard.requireSuperAdmin();
        if (softDeletePort == null) throw new BusinessException("UNSUPPORTED", "Soft delete port unavailable");
        softDeletePort.hardDeleteBanner(bannerId);
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_BULK_APPROVE", resourceType = "BANNER")
    public BulkActionResult bulkApproveBanners(List<Long> ids, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> approveBanner(id, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_BULK_REJECT", resourceType = "BANNER")
    public BulkActionResult bulkRejectBanners(List<Long> ids, String reason, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> rejectBanner(id, reason, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_BULK_SOFT_DELETE", resourceType = "BANNER")
    public BulkActionResult bulkSoftDeleteBanners(List<Long> ids, Long adminId) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> deleteBannerByAdmin(id, adminId)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_BULK_RESTORE", resourceType = "BANNER")
    public BulkActionResult bulkRestoreBanners(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> restoreBannerByAdmin(id)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "BANNER_BULK_HARD_DELETE", resourceType = "BANNER")
    public BulkActionResult bulkHardDeleteBanners(List<Long> ids) {
        SuperAdminGuard.requireSuperAdmin();
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try { IsolatedTxHelper.runInNewTransaction(transactionManager, () -> hardDeleteBannerByAdmin(id)); result.addSuccess(id); }
            catch (Exception ex) { result.addFailure(id, ex.getMessage()); }
        }
        return result;
    }
}
