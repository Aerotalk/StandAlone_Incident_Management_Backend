package com.grivetyglobals.invoiceiq.controller;

import com.grivetyglobals.invoiceiq.dto.*;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.Organization;
import com.grivetyglobals.invoiceiq.entity.PermissionGroup;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.service.AdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * AUD-002 & AUD-019: All endpoints enforce granular @PreAuthorize and @Valid input validation.
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @PreAuthorize("hasAuthority('org.create')")
    @PostMapping("/organizations")
    public ResponseEntity<Organization> createOrganization(@Valid @RequestBody OrganizationCreateRequest request) {
        return ResponseEntity.ok(adminService.createOrganization(request));
    }

    @PreAuthorize("hasAuthority('org.view')")
    @GetMapping("/organizations")
    public ResponseEntity<Page<Organization>> getAllOrganizations(Pageable pageable) {
        return ResponseEntity.ok(adminService.getAllOrganizations(pageable));
    }

    @PreAuthorize("hasAuthority('org.view')")
    @GetMapping("/organizations/{id}")
    public ResponseEntity<Organization> getOrganizationById(@PathVariable UUID id) {
        return ResponseEntity.ok(adminService.getOrganizationById(id));
    }

    @PreAuthorize("hasAuthority('org.edit')")
    @PutMapping("/organizations/{id}")
    public ResponseEntity<Organization> updateOrganization(
            @PathVariable UUID id,
            @Valid @RequestBody OrganizationUpdateRequest request) {
        return ResponseEntity.ok(adminService.updateOrganization(id, request));
    }

    @PreAuthorize("hasAuthority('company.create')")
    @PostMapping("/companies")
    public ResponseEntity<Company> createCompany(@Valid @RequestBody CompanyCreateRequest request) {
        return ResponseEntity.ok(adminService.createCompany(request));
    }

    @PreAuthorize("hasAnyAuthority('user.create', 'employee.create')")
    @PostMapping("/users")
    public ResponseEntity<User> createUser(@Valid @RequestBody UserCreateRequest request) {
        return ResponseEntity.ok(adminService.createUser(request));
    }

    @PreAuthorize("hasAnyAuthority('user.view', 'employee.view')")
    @GetMapping("/users")
    public ResponseEntity<Page<User>> getAllUsers(Pageable pageable) {
        return ResponseEntity.ok(adminService.getAllUsers(pageable));
    }

    @PreAuthorize("hasAnyAuthority('user.edit', 'employee.edit')")
    @PutMapping("/users/{userId}")
    public ResponseEntity<User> updateUser(
            @PathVariable UUID userId,
            @Valid @RequestBody UserUpdateRequest request) {
        return ResponseEntity.ok(adminService.updateUser(userId, request));
    }

    @PreAuthorize("hasAuthority('company.view')")
    @GetMapping("/companies")
    public ResponseEntity<Page<Company>> getAllCompanies(Pageable pageable) {
        return ResponseEntity.ok(adminService.getAllCompanies(pageable));
    }

    @PreAuthorize("hasAuthority('company.view')")
    @GetMapping("/companies/{id}")
    public ResponseEntity<Company> getCompanyById(@PathVariable UUID id) {
        return ResponseEntity.ok(adminService.getCompanyById(id));
    }

    @PreAuthorize("hasAnyAuthority('org.view', 'setting.view', 'company.view')")
    @GetMapping("/company/profile")
    public ResponseEntity<Company> getMyCompanyProfile(Principal principal) {
        return ResponseEntity.ok(adminService.getMyCompanyProfile(principal.getName()));
    }

    @PreAuthorize("hasAnyAuthority('org.edit', 'setting.edit', 'company.edit')")
    @PutMapping("/company/profile")
    public ResponseEntity<Company> updateMyCompanyProfile(
            Principal principal,
            @Valid @RequestBody CompanyUpdateRequest request) {
        Company company = adminService.getMyCompanyProfile(principal.getName());
        return ResponseEntity.ok(adminService.updateCompany(company.getId(), request));
    }

    @PreAuthorize("hasAuthority('company.edit')")
    @PutMapping("/companies/{id}")
    public ResponseEntity<Company> updateCompany(@PathVariable UUID id, @Valid @RequestBody CompanyUpdateRequest request) {
        return ResponseEntity.ok(adminService.updateCompany(id, request));
    }

    @PreAuthorize("hasAuthority('company.edit')")
    @PatchMapping("/companies/{id}/status")
    public ResponseEntity<Company> updateCompanyStatus(@PathVariable UUID id, @RequestParam String status) {
        return ResponseEntity.ok(adminService.updateCompanyStatus(id, status));
    }

    @PreAuthorize("hasAuthority('company.delete')")
    @DeleteMapping("/companies/{id}")
    public ResponseEntity<Void> deleteCompany(@PathVariable UUID id) {
        adminService.deleteCompany(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyAuthority('permission.view', 'role.view')")
    @GetMapping("/permissions/groups")
    public ResponseEntity<List<PermissionGroup>> getMyPermissionGroups() {
        return ResponseEntity.ok(adminService.getMyPermissionGroups());
    }
}
