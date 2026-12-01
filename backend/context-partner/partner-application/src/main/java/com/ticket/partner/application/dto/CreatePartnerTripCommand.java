package com.ticket.partner.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePartnerTripCommand {
    @NotBlank(message = "Trip code is required")
    @Size(max = 20, message = "Trip code must not exceed 20 characters")
    private String tripCode;

    @NotNull(message = "Vehicle ID is required")
    @Positive(message = "Vehicle ID must be positive")
    private Long vehicleId;

    @NotNull(message = "Departure station ID is required")
    @Positive(message = "Departure station ID must be positive")
    private Long departureStationId;

    @NotNull(message = "Arrival station ID is required")
    @Positive(message = "Arrival station ID must be positive")
    private Long arrivalStationId;

    @NotNull(message = "Departure time is required")
    private LocalDateTime departureTime;

    @NotNull(message = "Arrival time is required")
    private LocalDateTime arrivalTime;

    @NotNull(message = "Base price is required")
    @DecimalMin(value = "1", message = "Base price must be greater than zero")
    private BigDecimal basePrice;
}
