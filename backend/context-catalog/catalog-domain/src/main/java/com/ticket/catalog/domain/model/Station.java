package com.ticket.catalog.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Station {
    private Long id;
    private String code;
    private String name;
    private String city;
    private BigDecimal latitude;
    private BigDecimal longitude;
}
