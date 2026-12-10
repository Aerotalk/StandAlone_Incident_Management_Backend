package com.grivetyglobals.invoiceiq.repository.ticket;

import com.grivetyglobals.invoiceiq.entity.ticket.ServiceCatalog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ServiceCatalogRepository extends JpaRepository<ServiceCatalog, UUID> {
    List<ServiceCatalog> findByCompanyIdOrderByNameAsc(UUID companyId);
    Optional<ServiceCatalog> findByCompanyIdAndServiceCode(UUID companyId, String serviceCode);
    boolean existsByCompanyIdAndServiceCode(UUID companyId, String serviceCode);
}
