package com.ticket.catalog.application.usecase;

import com.ticket.catalog.application.dto.CreateStationCommand;
import com.ticket.catalog.application.dto.CreateTripCommand;
import com.ticket.catalog.application.dto.StationDto;
import com.ticket.catalog.application.dto.TripDto;
import com.ticket.shared.dto.BulkActionResult;

import java.util.List;

public interface AdminManageCatalogUseCase {
    List<StationDto> getAllStations();
    List<StationDto> getTrashedStations();
    StationDto updateStation(Long id, CreateStationCommand command);
    void deleteStation(Long id);
    void restoreStation(Long id);
    void hardDeleteStation(Long id);
    BulkActionResult bulkCreateStations(List<CreateStationCommand> commands);
    BulkActionResult bulkSoftDeleteStations(List<Long> ids);
    BulkActionResult bulkRestoreStations(List<Long> ids);
    BulkActionResult bulkHardDeleteStations(List<Long> ids);

    List<TripDto> getAllTrips();
    List<TripDto> getTrashedTrips();
    TripDto updateTrip(Long id, CreateTripCommand command);
    void deleteTrip(Long id);
    void restoreTrip(Long id);
    void hardDeleteTrip(Long id);
    BulkActionResult bulkCreateTrips(List<CreateTripCommand> commands);
    BulkActionResult bulkSoftDeleteTrips(List<Long> ids);
    BulkActionResult bulkRestoreTrips(List<Long> ids);
    BulkActionResult bulkHardDeleteTrips(List<Long> ids);
}
