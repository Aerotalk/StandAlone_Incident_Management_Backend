package com.grivetyglobals.invoiceiq.repository.ticket;

import com.grivetyglobals.invoiceiq.entity.ticket.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Repository interface for TicketRepository.
 */
@Repository
public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    List<Ticket> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    @Modifying
    @Query("UPDATE Ticket t SET t.serviceCatalog = null WHERE t.serviceCatalog.id = :serviceCatalogId")
    void clearServiceCatalogReference(@Param("serviceCatalogId") UUID serviceCatalogId);
}
