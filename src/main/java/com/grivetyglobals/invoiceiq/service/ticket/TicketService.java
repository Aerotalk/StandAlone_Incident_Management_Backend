package com.grivetyglobals.invoiceiq.service.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.TicketDto;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.ticket.ServiceCatalog;
import com.grivetyglobals.invoiceiq.entity.ticket.Ticket;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.ServiceCatalogRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.TicketRepository;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class TicketService {

    private final TicketRepository ticketRepository;
    private final CompanyRepository companyRepository;
    private final ServiceCatalogRepository serviceCatalogRepository;
    private final TicketMapper ticketMapper;
    private final TenantAccessGuard tenantAccessGuard;

    @Transactional(readOnly = true)
    public List<TicketDto> getTicketsByCompany(UUID companyId) {
        tenantAccessGuard.assertCompanyAccess(companyId, "Ticket", companyId);
        return ticketRepository.findByCompanyIdOrderByCreatedAtDesc(companyId)
                .stream()
                .map(ticketMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public TicketDto getTicket(UUID id) {
        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found"));
        tenantAccessGuard.assertCompanyAccess(ticket.getCompany().getId(), "Ticket", ticket.getId());
        return ticketMapper.toDto(ticket);
    }

    public TicketDto createTicket(UUID companyId, TicketDto dto) {
        tenantAccessGuard.assertCompanyAccess(companyId, "Ticket", companyId);
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));

        Ticket ticket = ticketMapper.toEntity(dto);
        ticket.setCompany(company);

        if (dto.getServiceCatalogId() != null) {
            ticket.setServiceCatalog(resolveAuthorizedServiceCatalog(dto.getServiceCatalogId(), companyId));
        }

        if (ticket.getTicketNo() == null || ticket.getTicketNo().isBlank()) {
            ticket.setTicketNo("INC-" + System.currentTimeMillis());
        }
        if (ticket.getState() == null || ticket.getState().isBlank()) {
            ticket.setState("New");
        }

        Ticket saved = ticketRepository.save(ticket);
        return ticketMapper.toDto(saved);
    }

    public TicketDto updateTicket(UUID id, TicketDto dto) {
        Ticket existing = ticketRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found"));
        UUID companyId = existing.getCompany().getId();
        tenantAccessGuard.assertCompanyAccess(companyId, "Ticket", existing.getId());

        ticketMapper.updateEntityFromDto(dto, existing);

        if (dto.getServiceCatalogId() != null) {
            existing.setServiceCatalog(resolveAuthorizedServiceCatalog(dto.getServiceCatalogId(), companyId));
        }

        Ticket updated = ticketRepository.save(existing);
        return ticketMapper.toDto(updated);
    }

    public void deleteTicket(UUID id) {
        Ticket existing = ticketRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found"));
        tenantAccessGuard.assertCompanyAccess(existing.getCompany().getId(), "Ticket", existing.getId());
        ticketRepository.delete(existing);
    }

    private ServiceCatalog resolveAuthorizedServiceCatalog(UUID serviceCatalogId, UUID expectedCompanyId) {
        ServiceCatalog catalog = serviceCatalogRepository.findById(serviceCatalogId)
                .orElseThrow(() -> new ResourceNotFoundException("Service catalog item not found"));
        UUID catalogCompanyId = catalog.getCompany().getId();
        tenantAccessGuard.assertCompanyAccess(catalogCompanyId, "ServiceCatalog", catalog.getId());
        if (!catalogCompanyId.equals(expectedCompanyId)) {
            throw new AccessDeniedException("Service catalog item does not belong to the ticket's company.");
        }
        return catalog;
    }
}
