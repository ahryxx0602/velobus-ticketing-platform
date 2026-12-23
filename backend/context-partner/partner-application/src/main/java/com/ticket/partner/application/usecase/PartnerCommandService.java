package com.ticket.partner.application.usecase;

import com.ticket.partner.application.dto.*;
import com.ticket.shared.dto.BulkActionResult;

import java.util.List;

public interface PartnerCommandService {
    OperatorResponse registerOperator(Long userId, RegisterOperatorCommand cmd);
    OperatorResponse updateOperatorProfile(Long userId, UpdateOperatorProfileCommand cmd);
    VehicleResponse createVehicle(Long userId, VehicleCommand cmd);
    VehicleResponse updateVehicle(Long userId, Long vehicleId, VehicleCommand cmd);
    void setVehicleMaintenance(Long userId, Long vehicleId);
    void activateVehicle(Long userId, Long vehicleId);
    void softDeleteVehicle(Long userId, Long vehicleId);
    List<VehicleResponse> getTrashedVehicles(Long userId);
    void restoreVehicle(Long userId, Long vehicleId);
    BulkActionResult bulkCreateVehicles(Long userId, List<VehicleCommand> commands);
    BulkActionResult bulkSetVehicleStatus(Long userId, List<Long> ids, boolean maintenance);
    BulkActionResult bulkSoftDeleteVehicles(Long userId, List<Long> ids);
    BulkActionResult bulkRestoreVehicles(Long userId, List<Long> ids);

    DriverResponse createDriver(Long userId, DriverCommand cmd);
    DriverResponse updateDriver(Long userId, Long driverId, DriverCommand cmd);
    void softDeleteDriver(Long userId, Long driverId);
    List<DriverResponse> getTrashedDrivers(Long userId);
    void restoreDriver(Long userId, Long driverId);
    BulkActionResult bulkCreateDrivers(Long userId, List<DriverCommand> commands);
    BulkActionResult bulkSoftDeleteDrivers(Long userId, List<Long> ids);
    BulkActionResult bulkRestoreDrivers(Long userId, List<Long> ids);

    WithdrawalResponse requestWithdrawal(Long userId, WithdrawalCommand cmd);
    BannerResponse registerBanner(Long userId, BannerCommand cmd);
    void softDeleteBanner(Long userId, Long bannerId);
    List<BannerResponse> getTrashedBanners(Long userId);
    void restoreBanner(Long userId, Long bannerId);
    BulkActionResult bulkSoftDeleteBanners(Long userId, List<Long> ids);
    BulkActionResult bulkRestoreBanners(Long userId, List<Long> ids);

    PartnerTripResponse createTrip(Long userId, CreatePartnerTripCommand cmd);
    BulkActionResult bulkCreateTrips(Long userId, List<CreatePartnerTripCommand> commands);
}
