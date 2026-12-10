package com.grivetyglobals.invoiceiq.controller.ticket;

import com.grivetyglobals.invoiceiq.dto.ticket.KBDto;
import com.grivetyglobals.invoiceiq.service.ticket.KBService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * AUD-002, AUD-003, AUD-019:
 * REST controller for managing Knowledge Base (KB) articles with granular RBAC,
 * tenant isolation, and Bean Validation.
 */
@RestController
@RequestMapping("/api/admin/kb")
@RequiredArgsConstructor
public class KBController {

    private final KBService kbService;

    @PreAuthorize("hasAnyAuthority('ticket.kb.view', 'ticket.kb.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping
    public ResponseEntity<List<KBDto>> getArticles(@RequestParam UUID companyId) {
        return ResponseEntity.ok(kbService.getArticlesByCompany(companyId));
    }

    @PreAuthorize("hasAnyAuthority('ticket.kb.view', 'ticket.kb.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<KBDto> getArticle(@PathVariable UUID id) {
        return ResponseEntity.ok(kbService.getArticle(id));
    }

    @PreAuthorize("hasAnyAuthority('ticket.kb.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PostMapping
    public ResponseEntity<KBDto> createArticle(@RequestParam UUID companyId, @Valid @RequestBody KBDto dto) {
        return ResponseEntity.ok(kbService.createArticle(companyId, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.kb.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<KBDto> updateArticle(@PathVariable UUID id, @Valid @RequestBody KBDto dto) {
        return ResponseEntity.ok(kbService.updateArticle(id, dto));
    }

    @PreAuthorize("hasAnyAuthority('ticket.kb.manage', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteArticle(@PathVariable UUID id) {
        kbService.deleteArticle(id);
        return ResponseEntity.noContent().build();
    }
}
