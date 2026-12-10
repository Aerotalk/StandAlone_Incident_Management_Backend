package com.grivetyglobals.invoiceiq.entity.ticket;

import com.grivetyglobals.invoiceiq.entity.Company;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Standalone ITSM Service Catalog / Affected Application entity.
 * Replaces any cross-module foreign key to external portfolio or delivery modules.
 */
@Entity
@Table(name = "service_catalog", uniqueConstraints = {
        @UniqueConstraint(name = "uk_service_catalog_company_code", columnNames = {"company_id", "service_code"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class ServiceCatalog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "service_code", length = 50, nullable = false)
    private String serviceCode;

    @Column(length = 150, nullable = false)
    private String name;

    @Column(length = 100)
    private String category;

    @Column(name = "owner_team", length = 150)
    private String ownerTeam;

    /**
     * Criticality tier: TIER_1 (Mission Critical), TIER_2 (Business Important), TIER_3 (Standard).
     */
    @Builder.Default
    @Column(length = 30, nullable = false)
    private String tier = "TIER_2";

    /**
     * Operational status: ACTIVE, DEGRADED, MAINTENANCE, RETIRED.
     */
    @Builder.Default
    @Column(length = 30, nullable = false)
    private String status = "ACTIVE";

    @Column(columnDefinition = "TEXT")
    private String description;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
