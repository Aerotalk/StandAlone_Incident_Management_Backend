package com.grivetyglobals.invoiceiq.controller.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.TicketDto;
import com.grivetyglobals.invoiceiq.service.ticket.TicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * AUD-002, AUD-003, AUD-019:
 * REST controller for managing incidents and support tickets with granular RBAC,
 * tenant isolation, and Bean Validation.
 */
@RestController
@RequestMapping("/api/admin/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketService;

    @PreAuthorize("hasAnyAuthority('ticket.view', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping
    public ResponseEntity<List<TicketDto>> getTickets(@RequestParam UUID companyId) {
        return ResponseEntity.ok(ticketService.getTicketsByCompany(companyId));
    }

    @PreAuthorize("hasAnyAuthority('ticket.view', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<TicketDto> getTicket(@PathVariable UUID id) {
        return ResponseEntity.ok(ticketService.getTicket(id));
    }

    @PreAuthorize("hasAnyAuthority('ticket.create', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PostMapping
    public ResponseEntity<TicketDto> createTicket(@RequestParam UUID companyId, @Valid @RequestBody TicketDto dto) {
        return ResponseEntity.ok(ticketService.createTicket(companyId, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.edit', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<TicketDto> updateTicket(@PathVariable UUID id, @Valid @RequestBody TicketDto dto) {
        return ResponseEntity.ok(ticketService.updateTicket(id, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.delete', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTicket(@PathVariable UUID id) {
        ticketService.deleteTicket(id);
        return ResponseEntity.noContent().build();
    }
}
