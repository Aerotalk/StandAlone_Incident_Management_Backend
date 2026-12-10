package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.dto.ApplicationRequest;
import com.grivetyglobals.invoiceiq.entity.Application;
import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.CompanyApplication;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.entity.UserApplication;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.ApplicationRepository;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApplicationRegistryService {

    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final TenantAccessGuard tenantAccessGuard;
    private final AuditService auditService;

    @Transactional
    public Application createApplication(ApplicationRequest request) {
        if (applicationRepository.existsByApplicationName(request.getApplicationName())) {
            throw new BusinessValidationException("Application with name " + request.getApplicationName() + " already exists.");
        }
        Application app = Application.builder()
                .applicationCode(request.getApplicationCode())
                .applicationName(request.getApplicationName())
                .applicationRoute(request.getApplicationRoute())
                .icon(request.getIcon())
                .description(request.getDescription())
                .status(request.getStatus())
                .build();
        Application saved = applicationRepository.save(app);

        UUID userId = SecurityUtils.getCurrentUser().getId();
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        auditService.logActivity("APPLICATION_CREATED", "Created application: " + request.getApplicationName(),
                saved.getId(), "Application", userId, organizationId);
        return saved;
    }

    public List<Application> getAllApplications() {
        return applicationRepository.findAll();
    }

    @Transactional
    public void assignApplicationsToUser(UUID targetUserId, List<UUID> applicationIds) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getOrganization() != null) {
            tenantAccessGuard.assertOrganizationAccess(user.getOrganization().getId(), "User", user.getId());
        }

        List<Application> applications = applicationRepository.findAllById(applicationIds);
        if (applications.size() != applicationIds.size()) {
            throw new ResourceNotFoundException("One or more applications not found");
        }

        user.getUserApplications().clear();
        for (Application app : applications) {
            user.getUserApplications().add(UserApplication.builder()
                    .user(user)
                    .application(app)
                    .isEnabled(true)
                    .build());
        }
        userRepository.save(user);

        UUID actorId = SecurityUtils.getCurrentUser().getId();
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        auditService.logActivity("USER_APPLICATIONS_UPDATED", "Updated application access for user " + user.getEmail(),
                targetUserId, "User", actorId, organizationId);
    }

    @Transactional
    public void assignApplicationsToCompany(UUID companyId, List<UUID> applicationIds) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found"));
        tenantAccessGuard.assertCompanyAccess(company.getId(), "Company", company.getId());

        List<Application> applications = applicationRepository.findAllById(applicationIds);
        if (applications.size() != applicationIds.size()) {
            throw new ResourceNotFoundException("One or more applications not found");
        }

        company.getCompanyApplications().clear();
        for (Application app : applications) {
            company.getCompanyApplications().add(CompanyApplication.builder()
                    .company(company)
                    .application(app)
                    .status("Active")
                    .build());
        }
        companyRepository.save(company);

        UUID actorId = SecurityUtils.getCurrentUser().getId();
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        auditService.logActivity("COMPANY_APPLICATIONS_UPDATED", "Updated module assignments for company " + company.getCompanyName(),
                companyId, "Company", actorId, organizationId);
    }
}
