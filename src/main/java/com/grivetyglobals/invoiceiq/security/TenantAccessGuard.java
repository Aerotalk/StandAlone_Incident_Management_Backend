package com.grivetyglobals.invoiceiq.security;

import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.entity.UserRole;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * AUD-003 (ISO A.8.3 / SOC 2 CC6.1, C1.1):
 * Central multi-tenant isolation guard preventing cross-tenant IDOR / BOLA across
 * organizations, companies, entities, and file downloads.
 */
@Component
@RequiredArgsConstructor
public class TenantAccessGuard {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public boolean isSuperAdmin(User user) {
        if (user == null) return false;
        return user.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SUPER_ADMIN".equals(a.getAuthority()));
    }

    public boolean isOrgAdmin(User user) {
        if (user == null) return false;
        return user.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ORG_ADMIN".equals(a.getAuthority()));
    }

    public void assertOrganizationAccess(UUID targetOrgId, String resourceType, UUID resourceId) {
        if (targetOrgId == null) return;
        User currentUser = SecurityUtils.getCurrentUser();
        if (isSuperAdmin(currentUser)) return;

        UUID callerOrgId = currentUser.getOrganization() != null ? currentUser.getOrganization().getId() : null;
        if (callerOrgId == null || !callerOrgId.equals(targetOrgId)) {
            recordViolation(currentUser, resourceType, resourceId, "organizationId", targetOrgId);
            throw new AccessDeniedException("Access denied: resource belongs to another organization.");
        }
    }

    public void assertCompanyAccess(UUID targetCompanyId, String resourceType, UUID resourceId) {
        if (targetCompanyId == null) return;
        User currentUser = SecurityUtils.getCurrentUser();
        if (isSuperAdmin(currentUser)) return;

        Company targetCompany = companyRepository.findById(targetCompanyId).orElse(null);
        UUID targetOrgId = (targetCompany != null && targetCompany.getOrganization() != null)
                ? targetCompany.getOrganization().getId()
                : null;

        UUID callerOrgId = currentUser.getOrganization() != null ? currentUser.getOrganization().getId() : null;
        if (targetOrgId != null && (callerOrgId == null || !callerOrgId.equals(targetOrgId))) {
            recordViolation(currentUser, resourceType, resourceId, "companyId(orgMismatch)", targetCompanyId);
            throw new AccessDeniedException("Access denied: company belongs to another organization.");
        }

        if (isOrgAdmin(currentUser)) {
            return; // Org admins have access to all companies inside their verified organization
        }

        Set<UUID> allowedCompanyIds = getAuthorizedCompanyIds(currentUser);
        if (!allowedCompanyIds.contains(targetCompanyId)) {
            recordViolation(currentUser, resourceType, resourceId, "companyId", targetCompanyId);
            throw new AccessDeniedException("Access denied: you are not authorized for this company.");
        }
    }

    public void assertTenantAccess(UUID targetOrgId, UUID targetCompanyId, String resourceType, UUID resourceId) {
        if (targetCompanyId != null) {
            assertCompanyAccess(targetCompanyId, resourceType, resourceId);
        }
        if (targetOrgId != null) {
            assertOrganizationAccess(targetOrgId, resourceType, resourceId);
        }
    }

    public UUID resolveAuthorizedCompanyId(UUID requestedCompanyId) {
        User currentUser = SecurityUtils.getCurrentUser();
        if (requestedCompanyId != null) {
            assertCompanyAccess(requestedCompanyId, "Company", requestedCompanyId);
            return requestedCompanyId;
        }
        if (currentUser.getCompany() != null) {
            return currentUser.getCompany().getId();
        }
        Set<UUID> allowed = getAuthorizedCompanyIds(currentUser);
        if (!allowed.isEmpty()) {
            return allowed.iterator().next();
        }
        throw new AccessDeniedException("No authorized company context found.");
    }

    public Set<UUID> getAuthorizedCompanyIds(User detachedUser) {
        Set<UUID> ids = new HashSet<>();
        if (detachedUser == null) return ids;
        if (detachedUser.getCompany() != null && detachedUser.getCompany().getId() != null) {
            ids.add(detachedUser.getCompany().getId());
        }
        User hydrated = userRepository.findById(detachedUser.getId()).orElse(detachedUser);
        if (hydrated.getCompany() != null && hydrated.getCompany().getId() != null) {
            ids.add(hydrated.getCompany().getId());
        }
        if (hydrated.getUserRoles() != null) {
            for (UserRole ur : hydrated.getUserRoles()) {
                if (ur.getCompany() != null && ur.getCompany().getId() != null) {
                    ids.add(ur.getCompany().getId());
                }
            }
        }
        return ids;
    }

    private void recordViolation(User caller, String resourceType, UUID resourceId, String dimension, UUID attemptedTenantId) {
        UUID callerOrgId = caller.getOrganization() != null ? caller.getOrganization().getId() : null;
        auditService.logSecurityEvent(
                "TENANT_ACCESS_VIOLATION",
                resourceType != null ? resourceType : "Unknown",
                resourceId,
                Map.of("dimension", dimension, "attemptedTenantId", String.valueOf(attemptedTenantId)),
                caller.getId(),
                callerOrgId
        );
    }
}
