package com.ticket.partner.application.service;

import com.ticket.partner.application.dto.*;
import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.domain.model.*;
import com.ticket.partner.domain.port.*;
import com.ticket.shared.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PartnerQueryServiceImpl implements PartnerQueryService {

    public static final BigDecimal DEFAULT_GLOBAL_COMMISSION = BigDecimal.valueOf(10.0);
    public static final String DEFAULT_PLATFORM_NAME = "VeloBus";
    public static final String DEFAULT_SUPPORT_HOTLINE = "1900-6067";
    public static final int DEFAULT_SEAT_HOLD_TTL_MINUTES = 10;
    public static final int DEFAULT_TURNAROUND_BUFFER_MINUTES = 30;
    public static final int DEFAULT_ESCROW_SETTLEMENT_DELAY_HOURS = 2;

    private final BusOperatorRepository operatorRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final OperatorWalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WithdrawalRequestRepository withdrawalRepository;
    private final BannerRepository bannerRepository;
    private final SystemSettingRepository systemSettingRepository;
    private final PartnerCatalogPort partnerCatalogPort;

    @Override
    public com.ticket.shared.dto.PageResponse<PartnerTripResponse> getMyTrips(Long userId, String status, Long vehicleId, int page, int size) {
        BusOperator operator = getOperatorByUserId(userId);
        if (partnerCatalogPort == null) {
            return com.ticket.shared.dto.PageResponse.of(Collections.emptyList(), page, size, 0);
        }
        com.ticket.shared.dto.PageResponse<PartnerTripDto> rawPage = partnerCatalogPort.findOperatorTrips(
                operator.getId(), status, vehicleId, page, size
        );
        List<PartnerTripResponse> items = rawPage.getItems().stream()
                .map(dto -> PartnerTripResponse.builder()
                        .id(dto.getId())
                        .tripCode(dto.getTripCode())
                        .operatorId(dto.getOperatorId())
                        .vehicleId(dto.getVehicleId())
                        .departureStationId(dto.getDepartureStationId())
                        .arrivalStationId(dto.getArrivalStationId())
                        .departureTime(dto.getDepartureTime())
                        .arrivalTime(dto.getArrivalTime())
                        .basePrice(dto.getBasePrice())
                        .status(dto.getStatus())
                        .build())
                .collect(Collectors.toList());
        return com.ticket.shared.dto.PageResponse.of(items, rawPage.getPage(), rawPage.getSize(), rawPage.getTotalElements());
    }

    @Override
    public OperatorResponse getMyOperatorProfile(Long userId) {
        return PartnerMapper.toResponse(getOperatorByUserId(userId));
    }

    @Override
    public List<VehicleResponse> getMyVehicles(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return vehicleRepository.findByOperatorId(operator.getId())
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<DriverResponse> getMyDrivers(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return driverRepository.findByOperatorId(operator.getId())
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public WalletResponse getMyWallet(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return walletRepository.findByOperatorId(operator.getId())
                .map(PartnerMapper::toResponse)
                .orElse(null);
    }

    @Override
    public List<WalletTransactionResponse> getMyWalletTransactions(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return transactionRepository.findByOperatorId(operator.getId())
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<WithdrawalResponse> getMyWithdrawalRequests(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return withdrawalRepository.findByOperatorId(operator.getId())
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<BannerResponse> getMyBanners(Long userId) {
        BusOperator operator = getOperatorByUserId(userId);
        return bannerRepository.findByOperatorId(operator.getId())
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<OperatorResponse> getAllOperators() {
        return operatorRepository.findAll()
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<WithdrawalResponse> getWithdrawalsByStatus(WithdrawalStatus status) {
        List<WithdrawalRequest> list = (status != null)
                ? withdrawalRepository.findByStatus(status)
                : Collections.emptyList();
        return list.stream().map(PartnerMapper::toResponse).collect(Collectors.toList());
    }

    @Override
    public List<BannerResponse> getAllBanners(BannerStatus status) {
        List<Banner> list = (status != null)
                ? bannerRepository.findByStatus(status)
                : bannerRepository.findAll();
        return list.stream().map(PartnerMapper::toResponse).collect(Collectors.toList());
    }

    @Override
    public List<BannerResponse> getActiveBanners(LocalDateTime now, int limit) {
        LocalDateTime queryTime = (now != null) ? now : LocalDateTime.now();
        int queryLimit = (limit > 0) ? limit : 10;
        return bannerRepository.findActiveBanners(queryTime, queryLimit)
                .stream()
                .map(PartnerMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public BigDecimal getEffectiveCommissionRate(Long operatorId) {
        if (operatorId != null) {
            var opOpt = operatorRepository.findById(operatorId);
            if (opOpt.isPresent() && opOpt.get().getCommissionRate() != null) {
                return opOpt.get().getCommissionRate();
            }
        }
        return getGlobalCommissionRate();
    }

    @Override
    public BigDecimal getGlobalCommissionRate() {
        return systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_COMMISSION_DEFAULT)
                .map(s -> {
                    try {
                        return new BigDecimal(s.getSettingValue());
                    } catch (Exception e) {
                        return DEFAULT_GLOBAL_COMMISSION;
                    }
                })
                .orElse(DEFAULT_GLOBAL_COMMISSION);
    }

    @Override
    public String getPlatformName() {
        return systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_PLATFORM_NAME)
                .map(SystemSetting::getSettingValue)
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .orElse(DEFAULT_PLATFORM_NAME);
    }

    @Override
    public String getSupportHotline() {
        return systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SUPPORT_HOTLINE)
                .map(SystemSetting::getSettingValue)
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .orElse(DEFAULT_SUPPORT_HOTLINE);
    }

    @Override
    public int getSeatHoldTtlMinutes() {
        return readIntSetting(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES, DEFAULT_SEAT_HOLD_TTL_MINUTES, 1);
    }

    @Override
    public int getTurnaroundBufferMinutes() {
        return readIntSetting(PartnerAdminServiceImpl.SETTING_TURNAROUND_BUFFER_MINUTES, DEFAULT_TURNAROUND_BUFFER_MINUTES, 0);
    }

    @Override
    public int getEscrowSettlementDelayHours() {
        return readIntSetting(PartnerAdminServiceImpl.SETTING_ESCROW_SETTLEMENT_DELAY_HOURS, DEFAULT_ESCROW_SETTLEMENT_DELAY_HOURS, 0);
    }

    private int readIntSetting(String key, int defaultValue, int minAllowed) {
        return systemSettingRepository.findByKey(key)
                .map(SystemSetting::getSettingValue)
                .map(val -> {
                    if (val == null || val.isBlank()) {
                        return defaultValue;
                    }
                    try {
                        int parsed = Integer.parseInt(val.trim());
                        return parsed >= minAllowed ? parsed : defaultValue;
                    } catch (NumberFormatException ex) {
                        return defaultValue;
                    }
                })
                .orElse(defaultValue);
    }

    @Override
    public Map<String, String> getAllSystemSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("platformName", getPlatformName());
        settings.put("supportHotline", getSupportHotline());
        settings.put("defaultCommissionRate", getGlobalCommissionRate().toPlainString());
        settings.put("seatHoldTtlMinutes", String.valueOf(getSeatHoldTtlMinutes()));
        settings.put("turnaroundBufferMinutes", String.valueOf(getTurnaroundBufferMinutes()));
        settings.put("escrowSettlementDelayHours", String.valueOf(getEscrowSettlementDelayHours()));
        return settings;
    }

    private BusOperator getOperatorByUserId(Long userId) {
        return operatorRepository.findByUserId(userId)
                .orElseThrow(() -> new BusinessException("OPERATOR_NOT_FOUND", "Operator profile not found for user: " + userId));
    }
}
