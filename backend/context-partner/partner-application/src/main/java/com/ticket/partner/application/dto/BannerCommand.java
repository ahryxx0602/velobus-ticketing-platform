package com.ticket.partner.application.dto;

import com.ticket.partner.domain.model.BannerPosition;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BannerCommand {
    @NotBlank(message = "Banner title is required")
    @Size(max = 200, message = "Banner title must not exceed 200 characters")
    private String title;

    @NotBlank(message = "Banner image URL is required")
    @Size(max = 500, message = "Banner image URL must not exceed 500 characters")
    private String imageUrl;

    @Size(max = 500, message = "Target URL must not exceed 500 characters")
    private String targetUrl;

    private BannerPosition position;
    private LocalDateTime startDate;
    private LocalDateTime endDate;

    @Min(value = 0, message = "Priority cannot be negative")
    private Integer priority;
}
