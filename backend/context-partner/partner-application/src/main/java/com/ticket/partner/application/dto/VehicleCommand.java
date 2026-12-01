package com.ticket.partner.application.dto;

import com.ticket.partner.domain.model.VehicleType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleCommand {
    @NotBlank(message = "Plate number is required")
    @Size(max = 30, message = "Plate number must not exceed 30 characters")
    private String plateNumber;

    @Size(max = 100, message = "Model name must not exceed 100 characters")
    private String modelName;

    @NotNull(message = "Vehicle type is required")
    private VehicleType vehicleType;

    @NotNull(message = "Total seats is required")
    @Min(value = 1, message = "Total seats must be at least 1")
    @Max(value = 100, message = "Total seats must not exceed 100")
    private Integer totalSeats;

    @Min(value = 1, message = "Seat rows must be at least 1")
    @Max(value = 60, message = "Seat rows must not exceed 60")
    private Integer seatRows;

    @Min(value = 1, message = "Seats per row must be at least 1")
    @Max(value = 10, message = "Seats per row must not exceed 10")
    private Integer seatsPerRow;

    @Min(value = 0, message = "VIP rows cannot be negative")
    @Max(value = 60, message = "VIP rows must not exceed 60")
    private Integer vipRows;
}
