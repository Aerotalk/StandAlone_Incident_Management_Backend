package com.grivetyglobals.invoiceiq.controller.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.ServiceCatalogDto;
import com.grivetyglobals.invoiceiq.service.ticket.ServiceCatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * AUD-002 & AUD-003 & AUD-019:
 * REST controller for managing standalone Service Catalog / Affected Application items
 * with granular RBAC, tenant isolation, and Bean Validation.
 */
@RestController
@RequestMapping("/api/admin/service-catalog")
@RequiredArgsConstructor
public class ServiceCatalogController {

    private final ServiceCatalogService serviceCatalogService;

    @PreAuthorize("hasAnyAuthority('ticket.catalog.view', 'ticket.catalog.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping
    public ResponseEntity<List<ServiceCatalogDto>> listByCompany(@RequestParam UUID companyId) {
        return ResponseEntity.ok(serviceCatalogService.getByCompany(companyId));
    }

    @PreAuthorize("hasAnyAuthority('ticket.catalog.view', 'ticket.catalog.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<ServiceCatalogDto> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(serviceCatalogService.getById(id));
    }

    @PreAuthorize("hasAnyAuthority('ticket.catalog.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PostMapping
    public ResponseEntity<ServiceCatalogDto> create(@RequestParam UUID companyId, @Valid @RequestBody ServiceCatalogDto dto) {
        return ResponseEntity.ok(serviceCatalogService.create(companyId, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.catalog.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<ServiceCatalogDto> update(@PathVariable UUID id, @Valid @RequestBody ServiceCatalogDto dto) {
        return ResponseEntity.ok(serviceCatalogService.update(id, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.catalog.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        serviceCatalogService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
