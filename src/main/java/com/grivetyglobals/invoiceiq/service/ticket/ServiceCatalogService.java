package com.grivetyglobals.invoiceiq.service.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.ServiceCatalogDto;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.ticket.ServiceCatalog;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.ServiceCatalogRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.TicketRepository;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class ServiceCatalogService {

    private final ServiceCatalogRepository serviceCatalogRepository;
    private final TicketRepository ticketRepository;
    private final CompanyRepository companyRepository;
    private final TenantAccessGuard tenantAccessGuard;

    @Transactional(readOnly = true)
    public List<ServiceCatalogDto> getByCompany(UUID companyId) {
        tenantAccessGuard.assertCompanyAccess(companyId, "ServiceCatalog", companyId);
        return serviceCatalogRepository.findByCompanyIdOrderByNameAsc(companyId)
                .stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ServiceCatalogDto getById(UUID id) {
        ServiceCatalog entity = serviceCatalogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service catalog item not found"));
        tenantAccessGuard.assertCompanyAccess(entity.getCompany().getId(), "ServiceCatalog", entity.getId());
        return toDto(entity);
    }

    public ServiceCatalogDto create(UUID companyId, ServiceCatalogDto dto) {
        tenantAccessGuard.assertCompanyAccess(companyId, "ServiceCatalog", companyId);
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));

        String code = (dto.getServiceCode() != null && !dto.getServiceCode().isBlank())
                ? dto.getServiceCode().trim().toUpperCase(Locale.ROOT)
                : "SVC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);

        if (serviceCatalogRepository.existsByCompanyIdAndServiceCode(companyId, code)) {
            throw new BusinessValidationException("Service code already exists for this company.");
        }

        ServiceCatalog entity = ServiceCatalog.builder()
                .company(company)
                .serviceCode(code)
                .name(dto.getName().trim())
                .category(dto.getCategory())
                .ownerTeam(dto.getOwnerTeam())
                .tier(dto.getTier() != null && !dto.getTier().isBlank() ? dto.getTier() : "TIER_2")
                .status(dto.getStatus() != null && !dto.getStatus().isBlank() ? dto.getStatus() : "ACTIVE")
                .description(dto.getDescription())
                .build();

        return toDto(serviceCatalogRepository.save(entity));
    }

    public ServiceCatalogDto update(UUID id, ServiceCatalogDto dto) {
        ServiceCatalog existing = serviceCatalogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service catalog item not found"));
        tenantAccessGuard.assertCompanyAccess(existing.getCompany().getId(), "ServiceCatalog", existing.getId());

        if (dto.getServiceCode() != null && !dto.getServiceCode().isBlank()) {
            String normalizedCode = dto.getServiceCode().trim().toUpperCase(Locale.ROOT);
            if (!normalizedCode.equalsIgnoreCase(existing.getServiceCode())
                    && serviceCatalogRepository.existsByCompanyIdAndServiceCode(existing.getCompany().getId(), normalizedCode)) {
                throw new BusinessValidationException("Service code already exists for this company.");
            }
            existing.setServiceCode(normalizedCode);
        }
        if (dto.getName() != null && !dto.getName().isBlank()) {
            existing.setName(dto.getName().trim());
        }
        if (dto.getCategory() != null) existing.setCategory(dto.getCategory());
        if (dto.getOwnerTeam() != null) existing.setOwnerTeam(dto.getOwnerTeam());
        if (dto.getTier() != null && !dto.getTier().isBlank()) existing.setTier(dto.getTier());
        if (dto.getStatus() != null && !dto.getStatus().isBlank()) existing.setStatus(dto.getStatus());
        if (dto.getDescription() != null) existing.setDescription(dto.getDescription());

        return toDto(serviceCatalogRepository.save(existing));
    }

    public void delete(UUID id) {
        ServiceCatalog existing = serviceCatalogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service catalog item not found"));
        tenantAccessGuard.assertCompanyAccess(existing.getCompany().getId(), "ServiceCatalog", existing.getId());
        ticketRepository.clearServiceCatalogReference(existing.getId());
        serviceCatalogRepository.delete(existing);
    }

    private ServiceCatalogDto toDto(ServiceCatalog entity) {
        return ServiceCatalogDto.builder()
                .id(entity.getId())
                .companyId(entity.getCompany() != null ? entity.getCompany().getId() : null)
                .serviceCode(entity.getServiceCode())
                .name(entity.getName())
                .category(entity.getCategory())
                .ownerTeam(entity.getOwnerTeam())
                .tier(entity.getTier())
                .status(entity.getStatus())
                .description(entity.getDescription())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
