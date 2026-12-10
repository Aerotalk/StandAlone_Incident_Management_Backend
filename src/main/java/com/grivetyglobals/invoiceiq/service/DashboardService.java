package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.dto.DashboardMetricsResponse;
import com.grivetyglobals.invoiceiq.repository.ApplicationRepository;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.RoleRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditService auditService;
    private final ApplicationRepository applicationRepository;

    public DashboardMetricsResponse getDashboardMetrics() {
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        long totalCompanies = organizationId != null ? companyRepository.countByOrganizationId(organizationId) : companyRepository.count();
        long totalUsers = organizationId != null ? userRepository.countByOrganizationId(organizationId) : userRepository.count();
        long totalRoles = roleRepository.count();
        long totalApplications = applicationRepository.count();

        return DashboardMetricsResponse.builder()
                .totalCompanies(totalCompanies)
                .totalEmployees(totalUsers)
                .totalDepartments(0L)
                .totalRoles(totalRoles)
                .totalApplications(totalApplications)
                .recentActivityLogs(auditService.getRecentActivity().stream().map(log -> (Object) log).collect(Collectors.toList()))
                .systemNotice("All services are operational!")
                .build();
    }
}
