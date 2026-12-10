package com.grivetyglobals.invoiceiq.dto.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * DTO for standalone Service Catalog / Affected Application items.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServiceCatalogDto {

    private UUID id;

    private UUID companyId;

    @Size(max = 50, message = "Service code must not exceed 50 characters")
    private String serviceCode;

    @NotBlank(message = "Service name is required")
    @Size(max = 150, message = "Service name must not exceed 150 characters")
    private String name;

    @Size(max = 100, message = "Category must not exceed 100 characters")
    private String category;

    @Size(max = 150, message = "Owner team must not exceed 150 characters")
    private String ownerTeam;

    @Pattern(regexp = "^(TIER_1|TIER_2|TIER_3)$", message = "Tier must be TIER_1, TIER_2, or TIER_3")
    private String tier;

    @Pattern(regexp = "^(ACTIVE|DEGRADED|MAINTENANCE|RETIRED)$", message = "Status must be ACTIVE, DEGRADED, MAINTENANCE, or RETIRED")
    private String status;

    @Size(max = 4000, message = "Description must not exceed 4000 characters")
    private String description;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
