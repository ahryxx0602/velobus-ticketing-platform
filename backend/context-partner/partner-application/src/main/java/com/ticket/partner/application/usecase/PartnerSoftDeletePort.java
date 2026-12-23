package com.ticket.partner.application.usecase;

import com.ticket.partner.application.dto.BannerResponse;
import com.ticket.partner.application.dto.DriverResponse;
import com.ticket.partner.application.dto.OperatorResponse;
import com.ticket.partner.application.dto.VehicleResponse;

import java.util.List;

/**
 * Port xử lý Soft Delete, Restore, Trash & Hard Delete (kèm kiểm tra FK/Ledger & IDOR)
 * cho các thực thể của context-partner.
 */
public interface PartnerSoftDeletePort {
    void softDeleteOperator(Long operatorId, Long adminId);
    List<OperatorResponse> getTrashedOperators();
    void restoreOperator(Long operatorId);
    void hardDeleteOperator(Long operatorId);

    void softDeleteBanner(Long bannerId, Long adminId);
    void softDeleteBannerOwned(Long bannerId, Long operatorId, Long userId);
    List<BannerResponse> getTrashedBanners();
    List<BannerResponse> getTrashedBannersByOperator(Long operatorId);
    void restoreBanner(Long bannerId);
    void restoreBannerOwned(Long bannerId, Long operatorId);
    void hardDeleteBanner(Long bannerId);

    void softDeleteVehicleOwned(Long vehicleId, Long operatorId, Long userId);
    List<VehicleResponse> getTrashedVehiclesByOperator(Long operatorId);
    void restoreVehicleOwned(Long vehicleId, Long operatorId);

    void softDeleteDriverOwned(Long driverId, Long operatorId, Long userId);
    List<DriverResponse> getTrashedDriversByOperator(Long operatorId);
    void restoreDriverOwned(Long driverId, Long operatorId);

    void verifyAllVehiclesOwned(List<Long> ids, Long operatorId, boolean requireActive);
    void verifyAllDriversOwned(List<Long> ids, Long operatorId, boolean requireActive);
    void verifyAllBannersOwned(List<Long> ids, Long operatorId, boolean requireActive);
}
