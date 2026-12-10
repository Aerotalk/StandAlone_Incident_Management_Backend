package com.grivetyglobals.invoiceiq.controller;

import com.grivetyglobals.invoiceiq.dto.ApplicationRequest;
import com.grivetyglobals.invoiceiq.entity.Application;
import com.grivetyglobals.invoiceiq.service.ApplicationRegistryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private final ApplicationRegistryService applicationRegistryService;

    @PreAuthorize("hasAuthority('setting.edit')")
    @PostMapping
    public ResponseEntity<Application> createApplication(@Valid @RequestBody ApplicationRequest request) {
        return ResponseEntity.ok(applicationRegistryService.createApplication(request));
    }

    @PreAuthorize("hasAuthority('setting.view')")
    @GetMapping
    public ResponseEntity<List<Application>> getAllApplications() {
        return ResponseEntity.ok(applicationRegistryService.getAllApplications());
    }

    @PreAuthorize("hasAuthority('setting.edit')")
    @PutMapping("/users/{userId}")
    public ResponseEntity<Void> assignApplicationsToUser(
            @PathVariable UUID userId,
            @RequestBody List<UUID> applicationIds) {
        applicationRegistryService.assignApplicationsToUser(userId, applicationIds);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("hasAuthority('setting.edit')")
    @PutMapping("/companies/{companyId}")
    public ResponseEntity<Void> assignApplicationsToCompany(
            @PathVariable UUID companyId,
            @RequestBody List<UUID> applicationIds) {
        applicationRegistryService.assignApplicationsToCompany(companyId, applicationIds);
        return ResponseEntity.ok().build();
    }
}
