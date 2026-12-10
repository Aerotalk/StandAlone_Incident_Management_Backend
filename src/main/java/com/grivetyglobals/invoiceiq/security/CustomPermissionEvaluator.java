package com.grivetyglobals.invoiceiq.security;

import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.Role;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.enums.DataScope;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.RoleRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.service.PermissionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.util.Set;
import java.util.UUID;

/**
 * Standalone CustomPermissionEvaluator supporting GLOBAL, ORGANIZATION, COMPANY, and OWN scopes
 * cleanly for core and incident management entities.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomPermissionEvaluator implements PermissionEvaluator {

    private final PermissionService permissionService;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;

    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        if (authentication == null || targetDomainObject == null || !(permission instanceof String requiredPermission)) {
            return false;
        }
        if (!hasAuthority(authentication, requiredPermission)) {
            return false;
        }
        if (!(authentication.getPrincipal() instanceof User user)) {
            return true;
        }
        DataScope scope = permissionService.getDataScopeForPermission(user, requiredPermission);
        if (scope == null) {
            return false;
        }
        return checkScopeAgainstObject(user, scope, targetDomainObject, requiredPermission);
    }

    @Override
    public boolean hasPermission(Authentication authentication, Serializable targetId, String targetType, Object permission) {
        if (authentication == null || targetId == null || targetType == null || !(permission instanceof String requiredPermission)) {
            return false;
        }
        if (!hasAuthority(authentication, requiredPermission)) {
            return false;
        }
        if (!(authentication.getPrincipal() instanceof User user)) {
            return true;
        }
        DataScope scope = permissionService.getDataScopeForPermission(user, requiredPermission);
        if (scope == null) {
            return false;
        }
        if (scope == DataScope.GLOBAL) {
            return true;
        }
        UUID id = UUID.fromString(targetId.toString());
        Object target = fetchEntity(targetType, id);
        if (target == null) {
            return false;
        }
        return checkScopeAgainstObject(user, scope, target, requiredPermission);
    }

    private boolean hasAuthority(Authentication authentication, String requiredPermission) {
        return authentication.getAuthorities().stream()
                .anyMatch(auth -> auth.getAuthority().equals(requiredPermission)
                        || auth.getAuthority().equals("ROLE_SUPER_ADMIN"));
    }

    private boolean checkScopeAgainstObject(User user, DataScope scope, Object target, String requiredPermission) {
        return switch (scope) {
            case GLOBAL -> true;
            case ORGANIZATION -> checkOrganizationScope(user, target);
            case COMPANY, DEPARTMENT, TEAM -> checkCompanyScope(user, target, requiredPermission);
            case OWN -> checkOwnScope(user, target, requiredPermission);
            case CUSTOM -> checkCompanyScope(user, target, requiredPermission);
        };
    }

    private Object fetchEntity(String targetType, UUID id) {
        return switch (targetType) {
            case "Role" -> roleRepository.findById(id).orElse(null);
            case "User" -> userRepository.findById(id).orElse(null);
            case "Company" -> companyRepository.findById(id).orElse(null);
            default -> {
                log.warn("Unknown targetType={} for permission evaluation", targetType);
                yield null;
            }
        };
    }

    private boolean checkOrganizationScope(User user, Object target) {
        UUID userOrgId = user.getOrganization() != null ? user.getOrganization().getId() : null;
        if (userOrgId == null) return false;
        UUID targetOrgId = extractOrganizationId(target);
        if (targetOrgId == null) return true;
        return userOrgId.equals(targetOrgId);
    }

    private boolean checkCompanyScope(User user, Object target, String requiredPermission) {
        UUID targetCompanyId = extractCompanyId(target);
        if (targetCompanyId == null) {
            return checkOrganizationScope(user, target);
        }
        Set<UUID> allowedCompanyIds = permissionService.getAllowedCompanyIdsForPermission(user, requiredPermission);
        if (allowedCompanyIds.contains(null)) {
            return checkOrganizationScope(user, target);
        }
        if (user.getCompany() != null && targetCompanyId.equals(user.getCompany().getId())) {
            return true;
        }
        return allowedCompanyIds.contains(targetCompanyId);
    }

    private boolean checkOwnScope(User user, Object target, String requiredPermission) {
        if (target instanceof User targetUser) {
            return targetUser.getId() != null && targetUser.getId().equals(user.getId());
        }
        return checkCompanyScope(user, target, requiredPermission);
    }

    private UUID extractOrganizationId(Object target) {
        if (target instanceof Role r) return r.getOrganization() != null ? r.getOrganization().getId() : null;
        if (target instanceof User u) return u.getOrganization() != null ? u.getOrganization().getId() : null;
        if (target instanceof Company c) return c.getOrganization() != null ? c.getOrganization().getId() : null;
        return null;
    }

    private UUID extractCompanyId(Object target) {
        if (target instanceof Role r) return r.getCompany() != null ? r.getCompany().getId() : null;
        if (target instanceof User u) return u.getCompany() != null ? u.getCompany().getId() : null;
        if (target instanceof Company c) return c.getId();
        return null;
    }
}
