package com.grivetyglobals.invoiceiq.controller;

import com.grivetyglobals.invoiceiq.dto.OrganizationUpdateRequest;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.Organization;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.OrganizationRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgController {

    private final OrganizationRepository organizationRepository;
    private final CompanyRepository companyRepository;

    @PreAuthorize("hasAuthority('org.view')")
    @GetMapping("/profile")
    public ResponseEntity<Organization> getMyOrganization() {
        User user = SecurityUtils.getCurrentUser();
        if (user.getOrganization() == null) {
            return ResponseEntity.ok(null);
        }
        return ResponseEntity.ok(organizationRepository.findById(user.getOrganization().getId()).orElse(null));
    }

    @PreAuthorize("hasAuthority('org.edit')")
    @PutMapping("/profile")
    public ResponseEntity<Organization> updateMyOrganization(@Valid @RequestBody OrganizationUpdateRequest request) {
        User user = SecurityUtils.getCurrentUser();
        if (user.getOrganization() == null) {
            return ResponseEntity.notFound().build();
        }
        Organization org = organizationRepository.findById(user.getOrganization().getId()).orElse(null);
        if (org == null) {
            return ResponseEntity.notFound().build();
        }

        org.setOrganizationName(request.getOrganizationName());
        org.setOrganizationType(request.getOrganizationType());
        org.setIndustry(request.getIndustry());
        org.setLegalName(request.getLegalName());
        org.setOrganizationEmail(request.getOrganizationEmail());
        org.setStatus(request.getStatus() != null ? request.getStatus() : org.getStatus());

        return ResponseEntity.ok(organizationRepository.save(org));
    }

    @PreAuthorize("hasAnyAuthority('company.view', 'org.view', 'employee.view', 'ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_COMPANY_ADMIN', 'ROLE_EMPLOYEE')")
    @GetMapping("/companies")
    public ResponseEntity<List<Map<String, Object>>> getMyOrganizationCompanies() {
        User user = SecurityUtils.getCurrentUser();
        UUID orgId = SecurityUtils.getCurrentOrganizationId();
        if (orgId == null) {
            return ResponseEntity.ok(Collections.emptyList());
        }

        List<Company> assignedCompanies = companyRepository.findAssignedCompaniesForUser(orgId, user.getId());
        List<Company> targetCompanies;
        if (!assignedCompanies.isEmpty()) {
            targetCompanies = assignedCompanies;
        } else {
            boolean isOrgAdmin = user.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("org.view")
                            || a.getAuthority().equals("ROLE_SUPER_ADMIN")
                            || a.getAuthority().equals("ROLE_ORG_ADMIN"));
            targetCompanies = isOrgAdmin ? companyRepository.findAllByOrganizationId(orgId) : Collections.emptyList();
        }

        List<Map<String, Object>> response = targetCompanies.stream()
                .map(company -> Map.<String, Object>of("id", company.getId(), "companyName", company.getCompanyName()))
                .toList();
        return ResponseEntity.ok(response);
    }
}
