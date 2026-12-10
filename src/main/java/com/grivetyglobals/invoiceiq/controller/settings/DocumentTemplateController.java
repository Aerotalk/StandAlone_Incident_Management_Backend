package com.grivetyglobals.invoiceiq.controller.settings;

import com.grivetyglobals.invoiceiq.dto.DocumentTemplateDto;
import com.grivetyglobals.invoiceiq.entity.DocumentTemplate;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.DocumentTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin/templates")
@RequiredArgsConstructor
public class DocumentTemplateController {

    private final DocumentTemplateRepository documentTemplateRepository;

    @PreAuthorize("hasAnyAuthority('setting.view', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping
    public ResponseEntity<List<DocumentTemplateDto>> getTemplates(@RequestParam(required = false) String type) {
        List<DocumentTemplate> templates = (type != null && !type.isBlank())
                ? documentTemplateRepository.findByTypeContainingIgnoreCase(type)
                : documentTemplateRepository.findAll();

        List<DocumentTemplateDto> dtos = templates.stream()
                .map(t -> DocumentTemplateDto.builder()
                        .id(t.getId())
                        .name(t.getName())
                        .filename(t.getFilename())
                        .type(t.getType())
                        .build())
                .collect(Collectors.toList());
        return ResponseEntity.ok(dtos);
    }

    @PreAuthorize("hasAnyAuthority('setting.view', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN')")
    @GetMapping("/{filename}")
    public ResponseEntity<String> getTemplateContent(@PathVariable String filename) {
        Optional<DocumentTemplate> templateOpt = documentTemplateRepository.findByFilename(filename);
        if (templateOpt.isEmpty()) {
            try {
                templateOpt = documentTemplateRepository.findById(UUID.fromString(filename));
            } catch (IllegalArgumentException ignored) {}
        }
        DocumentTemplate template = templateOpt.orElseThrow(() -> new ResourceNotFoundException("Template not found."));
        return ResponseEntity.ok(template.getContent());
    }
}
