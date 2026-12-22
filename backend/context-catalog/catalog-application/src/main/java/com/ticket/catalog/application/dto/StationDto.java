package com.ticket.catalog.application.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StationDto {
    private Long id;
    private String code;
    private String name;
    private String city;
    private BigDecimal latitude;
    private BigDecimal longitude;
}
