package com.ticket.catalog.presentation.controller;

import com.ticket.catalog.application.dto.CreateStationCommand;
import com.ticket.catalog.application.dto.CreateTripCommand;
import com.ticket.catalog.application.dto.StationDto;
import com.ticket.catalog.application.dto.TripDto;
import com.ticket.catalog.application.usecase.AdminManageCatalogUseCase;
import com.ticket.catalog.application.usecase.CancelTripUseCase;
import com.ticket.catalog.application.usecase.CreateStationUseCase;
import com.ticket.catalog.application.usecase.CreateTripUseCase;
import com.ticket.shared.dto.ApiResponse;
import com.ticket.shared.dto.BulkActionResult;
import com.ticket.shared.dto.BulkIdsRequest;
import com.ticket.shared.security.SuperAdminGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminCatalogController {

    private final CreateStationUseCase createStationUseCase;
    private final CreateTripUseCase createTripUseCase;
    private final CancelTripUseCase cancelTripUseCase;

    private AdminManageCatalogUseCase manageCatalogUseCase;

    @Autowired(required = false)
    public void setManageCatalogUseCase(AdminManageCatalogUseCase manageCatalogUseCase) {
        this.manageCatalogUseCase = manageCatalogUseCase;
    }

    @GetMapping("/stations")
    public ApiResponse<List<StationDto>> getStations() {
        List<StationDto> result = manageCatalogUseCase.getAllStations();
        return ApiResponse.ok("Stations retrieved successfully", result);
    }

    @PostMapping("/stations")
    public ApiResponse<StationDto> createStation(@Valid @RequestBody CreateStationCommand command) {
        StationDto result = createStationUseCase.execute(command);
        return ApiResponse.ok("Station created successfully", result);
    }

    @PutMapping("/stations/{id}")
    public ApiResponse<StationDto> updateStation(
            @PathVariable Long id,
            @Valid @RequestBody CreateStationCommand command) {
        StationDto result = manageCatalogUseCase.updateStation(id, command);
        return ApiResponse.ok("Station updated successfully", result);
    }

    @DeleteMapping("/stations/{id}")
    public ApiResponse<Void> deleteStation(@PathVariable Long id) {
        manageCatalogUseCase.deleteStation(id);
        return ApiResponse.ok("Station soft-deleted successfully", null);
    }

    @GetMapping("/stations/trash")
    public ApiResponse<List<StationDto>> getTrashedStations() {
        return ApiResponse.ok("Trashed stations retrieved successfully", manageCatalogUseCase.getTrashedStations());
    }

    @PostMapping("/stations/{id}/restore")
    public ApiResponse<Void> restoreStation(@PathVariable Long id) {
        manageCatalogUseCase.restoreStation(id);
        return ApiResponse.ok("Station restored successfully", null);
    }

    @DeleteMapping("/stations/{id}/hard")
    public ApiResponse<Void> hardDeleteStation(@PathVariable Long id) {
        SuperAdminGuard.requireSuperAdmin();
        manageCatalogUseCase.hardDeleteStation(id);
        return ApiResponse.ok("Station permanently deleted", null);
    }

    @PostMapping("/stations/bulk")
    public ApiResponse<BulkActionResult> bulkCreateStations(
            @NotEmpty(message = "Danh sách bến xe không được trống")
            @Size(max = 200, message = "Tối đa 200 bến xe mỗi lần")
            @RequestBody List<@Valid CreateStationCommand> commands) {
        return ApiResponse.ok("Bulk create stations processed", manageCatalogUseCase.bulkCreateStations(commands));
    }

    @PostMapping("/stations/bulk-soft-delete")
    public ApiResponse<BulkActionResult> bulkSoftDeleteStations(@Valid @RequestBody BulkIdsRequest request) {
        return ApiResponse.ok("Bulk soft-delete stations processed", manageCatalogUseCase.bulkSoftDeleteStations(request.getIds()));
    }

    @PostMapping("/stations/bulk-restore")
    public ApiResponse<BulkActionResult> bulkRestoreStations(@Valid @RequestBody BulkIdsRequest request) {
        return ApiResponse.ok("Bulk restore stations processed", manageCatalogUseCase.bulkRestoreStations(request.getIds()));
    }

    @PostMapping("/stations/bulk-hard-delete")
    public ApiResponse<BulkActionResult> bulkHardDeleteStations(@Valid @RequestBody BulkIdsRequest request) {
        SuperAdminGuard.requireSuperAdmin();
        return ApiResponse.ok("Bulk hard-delete stations processed", manageCatalogUseCase.bulkHardDeleteStations(request.getIds()));
    }

    @GetMapping("/trips")
    public ApiResponse<List<TripDto>> getTrips() {
        List<TripDto> result = manageCatalogUseCase.getAllTrips();
        return ApiResponse.ok("Trips retrieved successfully", result);
    }

    @PostMapping("/trips")
    public ApiResponse<TripDto> createTrip(@Valid @RequestBody CreateTripCommand command) {
        TripDto result = createTripUseCase.execute(command);
        return ApiResponse.ok("Trip and seat matrix created successfully", result);
    }

    @PutMapping("/trips/{id}")
    public ApiResponse<TripDto> updateTrip(
            @PathVariable Long id,
            @Valid @RequestBody CreateTripCommand command) {
        TripDto result = manageCatalogUseCase.updateTrip(id, command);
        return ApiResponse.ok("Trip updated successfully", result);
    }

    @PatchMapping("/trips/{id}/cancel")
    public ApiResponse<TripDto> cancelTrip(@PathVariable Long id) {
        TripDto result = cancelTripUseCase.execute(id);
        return ApiResponse.ok("Trip cancelled successfully", result);
    }

    @DeleteMapping("/trips/{id}")
    public ApiResponse<Void> deleteTrip(@PathVariable Long id) {
        manageCatalogUseCase.deleteTrip(id);
        return ApiResponse.ok("Trip soft-deleted successfully", null);
    }

    @GetMapping("/trips/trash")
    public ApiResponse<List<TripDto>> getTrashedTrips() {
        return ApiResponse.ok("Trashed trips retrieved successfully", manageCatalogUseCase.getTrashedTrips());
    }

    @PostMapping("/trips/{id}/restore")
    public ApiResponse<Void> restoreTrip(@PathVariable Long id) {
        manageCatalogUseCase.restoreTrip(id);
        return ApiResponse.ok("Trip restored successfully", null);
    }

    @DeleteMapping("/trips/{id}/hard")
    public ApiResponse<Void> hardDeleteTrip(@PathVariable Long id) {
        SuperAdminGuard.requireSuperAdmin();
        manageCatalogUseCase.hardDeleteTrip(id);
        return ApiResponse.ok("Trip permanently deleted", null);
    }

    @PostMapping("/trips/bulk")
    public ApiResponse<BulkActionResult> bulkCreateTrips(
            @NotEmpty(message = "Danh sách chuyến xe không được trống")
            @Size(max = 200, message = "Tối đa 200 chuyến xe mỗi lần")
            @RequestBody List<@Valid CreateTripCommand> commands) {
        return ApiResponse.ok("Bulk create trips processed", manageCatalogUseCase.bulkCreateTrips(commands));
    }

    @PostMapping("/trips/bulk-soft-delete")
    public ApiResponse<BulkActionResult> bulkSoftDeleteTrips(@Valid @RequestBody BulkIdsRequest request) {
        return ApiResponse.ok("Bulk soft-delete trips processed", manageCatalogUseCase.bulkSoftDeleteTrips(request.getIds()));
    }

    @PostMapping("/trips/bulk-restore")
    public ApiResponse<BulkActionResult> bulkRestoreTrips(@Valid @RequestBody BulkIdsRequest request) {
        return ApiResponse.ok("Bulk restore trips processed", manageCatalogUseCase.bulkRestoreTrips(request.getIds()));
    }

    @PostMapping("/trips/bulk-hard-delete")
    public ApiResponse<BulkActionResult> bulkHardDeleteTrips(@Valid @RequestBody BulkIdsRequest request) {
        SuperAdminGuard.requireSuperAdmin();
        return ApiResponse.ok("Bulk hard-delete trips processed", manageCatalogUseCase.bulkHardDeleteTrips(request.getIds()));
    }
}
