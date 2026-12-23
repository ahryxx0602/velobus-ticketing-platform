package com.ticket.partner.infrastructure.persistence.adapter;

import com.ticket.partner.application.dto.BannerResponse;
import com.ticket.partner.application.dto.DriverResponse;
import com.ticket.partner.application.dto.OperatorResponse;
import com.ticket.partner.application.dto.VehicleResponse;
import com.ticket.partner.application.usecase.PartnerSoftDeletePort;
import com.ticket.partner.infrastructure.persistence.entity.BannerJpaEntity;
import com.ticket.partner.infrastructure.persistence.entity.BusOperatorJpaEntity;
import com.ticket.partner.infrastructure.persistence.entity.DriverJpaEntity;
import com.ticket.partner.infrastructure.persistence.entity.VehicleJpaEntity;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataBannerRepository;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataBusOperatorRepository;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataDriverRepository;
import com.ticket.partner.infrastructure.persistence.repository.SpringDataVehicleRepository;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.EntityNotFoundException;
import com.ticket.shared.exception.ForbiddenException;
import com.ticket.shared.security.SuperAdminGuard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class PartnerSoftDeletePortImpl implements PartnerSoftDeletePort {

    private final SpringDataBusOperatorRepository operatorRepo;
    private final SpringDataBannerRepository bannerRepo;
    private final SpringDataVehicleRepository vehicleRepo;
    private final SpringDataDriverRepository driverRepo;

    @PersistenceContext
    private EntityManager entityManager;

    private long countNative(String sql, Long id) {
        if (entityManager == null) return 0L;
        Object single = entityManager.createNativeQuery(sql).setParameter(1, id).getSingleResult();
        return single instanceof Number n ? n.longValue() : 0L;
    }

    @Override
    @Transactional
    public void softDeleteOperator(Long operatorId, Long adminId) {
        BusOperatorJpaEntity entity = operatorRepo.findByIdAndDeletedAtIsNull(operatorId)
                .orElseThrow(() -> new EntityNotFoundException("BusOperator", operatorId));
        long activeTrips = countNative("SELECT COUNT(*) FROM trips WHERE deleted_at IS NULL AND operator_id = ?1 AND status IN ('SCHEDULED','DEPARTED')", operatorId);
        long unsettledTrips = countNative("SELECT COUNT(*) FROM trips WHERE deleted_at IS NULL AND operator_id = ?1 AND status != 'CANCELLED' AND settlement_status = 'UNSETTLED'", operatorId);
        long pendingWithdrawals = countNative("SELECT COUNT(*) FROM withdrawal_requests WHERE operator_id = ?1 AND status IN ('PENDING','PROCESSING')", operatorId);
        long nonZeroWallets = countNative("SELECT COUNT(*) FROM operator_wallets WHERE operator_id = ?1 AND (available_balance > 0 OR pending_settlement_balance > 0 OR locked_balance > 0 OR debt_balance > 0)", operatorId);
        if (activeTrips > 0 || unsettledTrips > 0 || pendingWithdrawals > 0 || nonZeroWallets > 0) {
            throw new BusinessException("OPERATOR_HAS_ACTIVE_OBLIGATIONS",
                    "Không thể xóa mềm nhà xe '" + entity.getBrandName() + "' vì còn chuyến hoạt động/chưa quyết toán, yêu cầu rút tiền hoặc số dư ví.");
        }
        entity.setDeletedAt(LocalDateTime.now());
        entity.setDeletedBy(adminId);
        operatorRepo.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OperatorResponse> getTrashedOperators() {
        return operatorRepo.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .map(o -> OperatorResponse.builder()
                        .id(o.getId()).userId(o.getUserId()).businessName(o.getBusinessName())
                        .brandName(o.getBrandName()).taxCode(o.getTaxCode())
                        .contactPhone(o.getContactPhone()).contactEmail(o.getContactEmail())
                        .logoUrl(o.getLogoUrl()).description(o.getDescription())
                        .commissionRate(o.getCommissionRate()).status(o.getStatus())
                        .rejectionReason(o.getRejectionReason()).createdAt(o.getCreatedAt())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    public void restoreOperator(Long operatorId) {
        BusOperatorJpaEntity entity = operatorRepo.findById(operatorId)
                .orElseThrow(() -> new EntityNotFoundException("BusOperator", operatorId));
        if (entity.getDeletedAt() == null) return;
        if (operatorRepo.existsByTaxCode(entity.getTaxCode())) {
            throw new BusinessException("TAX_CODE_EXISTS", "Mã số thuế '" + entity.getTaxCode() + "' đã tồn tại ở nhà xe đang hoạt động.");
        }
        if (operatorRepo.findByUserId(entity.getUserId()).isPresent()) {
            throw new BusinessException("OPERATOR_USER_EXISTS", "Tài khoản chủ nhà xe đã liên kết với hồ sơ khác.");
        }
        long activeUser = countNative("SELECT COUNT(*) FROM users WHERE id = ?1 AND deleted_at IS NULL", entity.getUserId());
        if (activeUser == 0) {
            throw new BusinessException("OPERATOR_USER_DELETED", "Tài khoản chủ nhà xe đã bị xóa mềm. Vui lòng khôi phục tài khoản trước.");
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        operatorRepo.save(entity);
    }

    @Override
    @Transactional
    public void hardDeleteOperator(Long operatorId) {
        SuperAdminGuard.requireSuperAdmin();
        BusOperatorJpaEntity entity = operatorRepo.findById(operatorId)
                .orElseThrow(() -> new EntityNotFoundException("BusOperator", operatorId));
        if (entity.getDeletedAt() == null) {
            throw new BusinessException("SOFT_DELETE_REQUIRED", "Phải xóa mềm nhà xe vào Thùng rác trước khi xóa vĩnh viễn.");
        }
        long linked = countNative("SELECT COUNT(*) FROM trips WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM vehicles WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM drivers WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM banners WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM operator_wallets WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM wallet_transactions WHERE operator_id = ?1", operatorId)
                + countNative("SELECT COUNT(*) FROM withdrawal_requests WHERE operator_id = ?1", operatorId);
        if (linked > 0) {
            throw new BusinessException("OPERATOR_HAS_LINKED_DATA",
                    "Không thể xóa vĩnh viễn nhà xe '" + entity.getBrandName() + "' vì còn dữ liệu ví, chuyến, xe, tài xế hoặc banner liên quan.");
        }
        operatorRepo.delete(entity);
    }

    @Override
    @Transactional
    public void softDeleteBanner(Long bannerId, Long adminId) {
        BannerJpaEntity entity = bannerRepo.findByIdAndDeletedAtIsNull(bannerId)
                .orElseThrow(() -> new EntityNotFoundException("Banner", bannerId));
        entity.setDeletedAt(LocalDateTime.now());
        entity.setDeletedBy(adminId);
        bannerRepo.save(entity);
    }

    @Override
    @Transactional
    public void softDeleteBannerOwned(Long bannerId, Long operatorId, Long userId) {
        BannerJpaEntity entity = bannerRepo.findByIdAndDeletedAtIsNull(bannerId)
                .orElseThrow(() -> new EntityNotFoundException("Banner", bannerId));
        if (!operatorId.equals(entity.getOperatorId())) {
            throw new ForbiddenException("FORBIDDEN_RESOURCE", "Bạn không có quyền xóa banner của nhà xe khác.");
        }
        entity.setDeletedAt(LocalDateTime.now());
        entity.setDeletedBy(userId);
        bannerRepo.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getTrashedBanners() {
        return bannerRepo.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .map(this::toBannerResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BannerResponse> getTrashedBannersByOperator(Long operatorId) {
        return bannerRepo.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .filter(b -> operatorId.equals(b.getOperatorId()))
                .map(this::toBannerResponse)
                .toList();
    }

    @Override
    @Transactional
    public void restoreBanner(Long bannerId) {
        BannerJpaEntity entity = bannerRepo.findById(bannerId)
                .orElseThrow(() -> new EntityNotFoundException("Banner", bannerId));
        if (entity.getDeletedAt() == null) return;
        if (entity.getStatus() == com.ticket.partner.domain.model.BannerStatus.ACTIVE
                && entity.getEndDate() != null && entity.getEndDate().isBefore(LocalDateTime.now())) {
            entity.setStatus(com.ticket.partner.domain.model.BannerStatus.EXPIRED);
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        bannerRepo.save(entity);
    }

    @Override
    @Transactional
    public void restoreBannerOwned(Long bannerId, Long operatorId) {
        BannerJpaEntity entity = bannerRepo.findById(bannerId)
                .orElseThrow(() -> new EntityNotFoundException("Banner", bannerId));
        if (!operatorId.equals(entity.getOperatorId())) {
            throw new ForbiddenException("FORBIDDEN_RESOURCE", "Bạn không có quyền khôi phục banner của nhà xe khác.");
        }
        if (entity.getDeletedAt() == null) return;
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        bannerRepo.save(entity);
    }

    @Override
    @Transactional
    public void hardDeleteBanner(Long bannerId) {
        SuperAdminGuard.requireSuperAdmin();
        BannerJpaEntity entity = bannerRepo.findById(bannerId)
                .orElseThrow(() -> new EntityNotFoundException("Banner", bannerId));
        if (entity.getDeletedAt() == null) {
            throw new BusinessException("SOFT_DELETE_REQUIRED", "Phải xóa mềm banner vào Thùng rác trước khi xóa vĩnh viễn.");
        }
        bannerRepo.delete(entity);
    }

    @Override
    @Transactional
    public void softDeleteVehicleOwned(Long vehicleId, Long operatorId, Long userId) {
        VehicleJpaEntity entity = vehicleRepo.findByIdAndOperatorId(vehicleId, operatorId)
                .orElseThrow(() -> new ForbiddenException("FORBIDDEN_RESOURCE", "Không tìm thấy xe thuộc nhà xe của bạn: " + vehicleId));
        long activeTrips = countNative("SELECT COUNT(*) FROM trips WHERE deleted_at IS NULL AND vehicle_id = ?1 AND status IN ('SCHEDULED','DEPARTED')", vehicleId);
        if (activeTrips > 0) {
            throw new BusinessException("VEHICLE_IN_USE", "Không thể xóa xe '" + entity.getPlateNumber() + "' vì đang có chuyến xe mở bán hoặc đang chạy.");
        }
        entity.setDeletedAt(LocalDateTime.now());
        entity.setDeletedBy(userId);
        vehicleRepo.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<VehicleResponse> getTrashedVehiclesByOperator(Long operatorId) {
        return vehicleRepo.findByOperatorIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(operatorId).stream()
                .map(v -> VehicleResponse.builder()
                        .id(v.getId()).operatorId(v.getOperatorId()).plateNumber(v.getPlateNumber())
                        .modelName(v.getModelName()).vehicleType(v.getVehicleType())
                        .totalSeats(v.getTotalSeats()).seatRows(v.getSeatRows())
                        .seatsPerRow(v.getSeatsPerRow()).vipRows(v.getVipRows())
                        .status(v.getStatus())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    public void restoreVehicleOwned(Long vehicleId, Long operatorId) {
        VehicleJpaEntity entity = vehicleRepo.findById(vehicleId)
                .orElseThrow(() -> new EntityNotFoundException("Vehicle", vehicleId));
        if (!operatorId.equals(entity.getOperatorId())) {
            throw new ForbiddenException("FORBIDDEN_RESOURCE", "Không có quyền khôi phục xe của nhà xe khác.");
        }
        if (entity.getDeletedAt() == null) return;
        if (vehicleRepo.existsByPlateNumber(entity.getPlateNumber())) {
            throw new BusinessException("PLATE_NUMBER_EXISTS", "Biển số '" + entity.getPlateNumber() + "' đã tồn tại ở xe đang hoạt động.");
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        vehicleRepo.save(entity);
    }

    @Override
    @Transactional
    public void softDeleteDriverOwned(Long driverId, Long operatorId, Long userId) {
        DriverJpaEntity entity = driverRepo.findByIdAndOperatorId(driverId, operatorId)
                .orElseThrow(() -> new ForbiddenException("FORBIDDEN_RESOURCE", "Không tìm thấy tài xế thuộc nhà xe của bạn: " + driverId));
        entity.setDeletedAt(LocalDateTime.now());
        entity.setDeletedBy(userId);
        driverRepo.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DriverResponse> getTrashedDriversByOperator(Long operatorId) {
        return driverRepo.findByOperatorIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(operatorId).stream()
                .map(d -> DriverResponse.builder()
                        .id(d.getId()).operatorId(d.getOperatorId())
                        .fullName(d.getFullName()).phone(d.getPhone())
                        .licenseNumber(d.getLicenseNumber()).status(d.getStatus())
                        .build())
                .toList();
    }

    @Override
    @Transactional
    public void restoreDriverOwned(Long driverId, Long operatorId) {
        DriverJpaEntity entity = driverRepo.findById(driverId)
                .orElseThrow(() -> new EntityNotFoundException("Driver", driverId));
        if (!operatorId.equals(entity.getOperatorId())) {
            throw new ForbiddenException("FORBIDDEN_RESOURCE", "Không có quyền khôi phục tài xế của nhà xe khác.");
        }
        if (entity.getDeletedAt() == null) return;
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        driverRepo.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public void verifyAllVehiclesOwned(List<Long> ids, Long operatorId, boolean requireActive) {
        Set<Long> unique = new HashSet<>(ids);
        for (Long id : unique) {
            VehicleJpaEntity v = vehicleRepo.findById(id)
                    .orElseThrow(() -> new ForbiddenException("FORBIDDEN_RESOURCE", "Không tìm thấy xe hợp lệ hoặc không thuộc quyền sở hữu: " + id));
            if (!operatorId.equals(v.getOperatorId()) || (requireActive && v.getDeletedAt() != null)) {
                throw new ForbiddenException("FORBIDDEN_RESOURCE", "ID xe không hợp lệ hoặc không thuộc quyền sở hữu: " + id);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void verifyAllDriversOwned(List<Long> ids, Long operatorId, boolean requireActive) {
        Set<Long> unique = new HashSet<>(ids);
        for (Long id : unique) {
            DriverJpaEntity d = driverRepo.findById(id)
                    .orElseThrow(() -> new ForbiddenException("FORBIDDEN_RESOURCE", "Không tìm thấy tài xế hợp lệ hoặc không thuộc quyền sở hữu: " + id));
            if (!operatorId.equals(d.getOperatorId()) || (requireActive && d.getDeletedAt() != null)) {
                throw new ForbiddenException("FORBIDDEN_RESOURCE", "ID tài xế không hợp lệ hoặc không thuộc quyền sở hữu: " + id);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void verifyAllBannersOwned(List<Long> ids, Long operatorId, boolean requireActive) {
        Set<Long> unique = new HashSet<>(ids);
        for (Long id : unique) {
            BannerJpaEntity b = bannerRepo.findById(id)
                    .orElseThrow(() -> new ForbiddenException("FORBIDDEN_RESOURCE", "Không tìm thấy banner hợp lệ hoặc không thuộc quyền sở hữu: " + id));
            if (!operatorId.equals(b.getOperatorId()) || (requireActive && b.getDeletedAt() != null)) {
                throw new ForbiddenException("FORBIDDEN_RESOURCE", "ID banner không hợp lệ hoặc không thuộc quyền sở hữu: " + id);
            }
        }
    }

    private BannerResponse toBannerResponse(BannerJpaEntity b) {
        return BannerResponse.builder()
                .id(b.getId()).operatorId(b.getOperatorId()).title(b.getTitle())
                .imageUrl(b.getImageUrl()).targetUrl(b.getTargetUrl()).position(b.getPosition())
                .startDate(b.getStartDate()).endDate(b.getEndDate()).priority(b.getPriority())
                .status(b.getStatus()).rejectionReason(b.getRejectionReason())
                .createdAt(b.getCreatedAt())
                .build();
    }
}
