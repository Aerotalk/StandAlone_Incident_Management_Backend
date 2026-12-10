package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.dto.RoleRequest;
import com.grivetyglobals.invoiceiq.entity.*;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.exception.ResourceNotFoundException;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.RoleRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import com.grivetyglobals.invoiceiq.security.TenantAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoleService {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final CompanyRepository companyRepository;
    private final CacheManager cacheManager;
    private final PermissionService permissionService;
    private final TenantAccessGuard tenantAccessGuard;

    @CacheEvict(value = "rolesList", allEntries = true)
    @Transactional
    public Role createRole(RoleRequest request) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();

        Role role = Role.builder()
                .roleName(request.getName())
                .description(request.getDescription())
                .systemRole(false)
                .status("ACTIVE")
                .build();
        if (currentOrgId != null) {
            role.setOrganization(Organization.builder().id(currentOrgId).build());
        }
        Role saved = roleRepository.save(role);
        auditService.logActivity("ROLE_CREATED", "Created role " + request.getName(), saved.getId(), "Role", currentUserId, currentOrgId);
        return saved;
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "rolesList", key = "#root.methodName + '_' + T(com.grivetyglobals.invoiceiq.security.SecurityUtils).getCurrentUser().getId()")
    public List<Role> getAllRoles() {
        User currentUser = SecurityUtils.getCurrentUser();
        currentUser = userRepository.findById(currentUser.getId()).orElse(currentUser);

        boolean isSuperAdmin = tenantAccessGuard.isSuperAdmin(currentUser);
        boolean isOrgAdmin = tenantAccessGuard.isOrgAdmin(currentUser);
        UUID orgId = SecurityUtils.getCurrentOrganizationId();

        List<Role> allRoles = (orgId != null)
                ? roleRepository.findAllWithPermissionsByOrgId(orgId)
                : roleRepository.findAll();

        if (isSuperAdmin || isOrgAdmin) {
            return allRoles.stream()
                    .filter(role -> !("ROLE_SUPER_ADMIN".equals(role.getRoleName()) && !isSuperAdmin))
                    .filter(role -> !("ROLE_ORG_ADMIN".equals(role.getRoleName()) && !isSuperAdmin))
                    .collect(Collectors.toList());
        }

        Set<String> myPermissions = permissionService.getEffectivePermissions(currentUser);
        return allRoles.stream()
                .filter(role -> !"ROLE_SUPER_ADMIN".equals(role.getRoleName()) && !"ROLE_ORG_ADMIN".equals(role.getRoleName()))
                .filter(role -> myPermissions.containsAll(getEffectivePermissionKeysForRole(role)))
                .collect(Collectors.toList());
    }

    private Set<String> getEffectivePermissionKeysForRole(Role role) {
        Set<String> keys = new HashSet<>();
        if (role.getRolePermissions() != null) {
            for (RolePermission rp : role.getRolePermissions()) {
                if (rp.getPermission() != null) keys.add(rp.getPermission().getPermissionKey());
            }
        }
        if (role.getRolePermissionGroups() != null) {
            for (RolePermissionGroup rpg : role.getRolePermissionGroups()) {
                if (rpg.getPermissionGroup() != null && rpg.getPermissionGroup().getPermissions() != null) {
                    for (PermissionGroupMapping m : rpg.getPermissionGroup().getPermissions()) {
                        if (m.getPermission() != null) keys.add(m.getPermission().getPermissionKey());
                    }
                }
            }
        }
        return keys;
    }

    public Role getRoleById(UUID id) {
        Role role = roleRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        if (role.getOrganization() != null) {
            tenantAccessGuard.assertOrganizationAccess(role.getOrganization().getId(), "Role", role.getId());
        }
        return role;
    }

    @CacheEvict(value = "rolesList", allEntries = true)
    @Transactional
    public Role updateRole(UUID id, RoleRequest request) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();

        Role role = getRoleById(id);
        role.setRoleName(request.getName());
        if (request.getDescription() != null) role.setDescription(request.getDescription());
        Role saved = roleRepository.save(role);
        auditService.logActivity("ROLE_UPDATED", "Updated role " + request.getName(), saved.getId(), "Role", currentUserId, currentOrgId);
        return saved;
    }

    @CacheEvict(value = "rolesList", allEntries = true)
    @Transactional
    public void deleteRole(UUID id) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();

        Role role = getRoleById(id);
        if (roleRepository.countUsersByRoleId(id) > 0) {
            throw new BusinessValidationException("Cannot delete this role because it is assigned to one or more users.");
        }
        roleRepository.delete(role);
        auditService.logActivity("ROLE_DELETED", "Deleted role " + role.getRoleName(), id, "Role", currentUserId, currentOrgId);
    }

    @CacheEvict(value = "rolesList", allEntries = true)
    @Transactional
    public Role cloneRole(UUID id) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();

        Role existingRole = getRoleById(id);
        Role clonedRole = Role.builder()
                .roleName(existingRole.getRoleName() + " - Copy")
                .organization(existingRole.getOrganization())
                .company(existingRole.getCompany())
                .systemRole(false)
                .status("ACTIVE")
                .build();
        Role saved = roleRepository.save(clonedRole);
        auditService.logActivity("ROLE_CLONED", "Cloned role " + existingRole.getRoleName(), saved.getId(), "Role", currentUserId, currentOrgId);
        return saved;
    }

    @Transactional
    public void assignRoleToUser(UUID roleId, UUID targetUserId) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();
        Role role = getRoleById(roleId);

        User currentUser = userRepository.findById(currentUserId).orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        boolean isSuperAdmin = tenantAccessGuard.isSuperAdmin(currentUser);
        boolean isOrgAdmin = tenantAccessGuard.isOrgAdmin(currentUser);

        if ("ROLE_SUPER_ADMIN".equals(role.getRoleName()) && !isSuperAdmin) {
            throw new AccessDeniedException("Only Super Admins can assign ROLE_SUPER_ADMIN.");
        }
        if ("ROLE_ORG_ADMIN".equals(role.getRoleName()) && !isSuperAdmin && !isOrgAdmin) {
            throw new AccessDeniedException("Only Super Admins or Org Admins can assign ROLE_ORG_ADMIN.");
        }
        if (!isSuperAdmin && !isOrgAdmin) {
            Set<String> myPermissions = permissionService.getEffectivePermissions(currentUser);
            if (!myPermissions.containsAll(getEffectivePermissionKeysForRole(role))) {
                throw new AccessDeniedException("Cannot assign a role containing permissions you do not possess.");
            }
        }

        User user = userRepository.findById(targetUserId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getOrganization() != null) {
            tenantAccessGuard.assertOrganizationAccess(user.getOrganization().getId(), "User", user.getId());
        }

        user.getUserRoles().add(UserRole.builder().user(user).role(role).build());
        userRepository.save(user);
        auditService.logActivity("ROLE_ASSIGNED", "Assigned role " + role.getRoleName() + " to user " + user.getEmail(),
                targetUserId, "User", currentUserId, currentOrgId);
        evictUserCache(user.getEmail());
    }

    @Transactional
    public void assignRolesToUser(UUID targetUserId, UUID companyId, List<UUID> roleIds) {
        UUID currentUserId = SecurityUtils.getCurrentUser().getId();
        UUID currentOrgId = SecurityUtils.getCurrentOrganizationId();
        User currentUser = userRepository.findById(currentUserId).orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        boolean isSuperAdmin = tenantAccessGuard.isSuperAdmin(currentUser);
        boolean isOrgAdmin = tenantAccessGuard.isOrgAdmin(currentUser);

        User user = userRepository.findById(targetUserId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getOrganization() != null) {
            tenantAccessGuard.assertOrganizationAccess(user.getOrganization().getId(), "User", user.getId());
        }

        Company company = null;
        if (companyId != null) {
            tenantAccessGuard.assertCompanyAccess(companyId, "Company", companyId);
            company = companyRepository.findById(companyId).orElseThrow(() -> new ResourceNotFoundException("Company not found"));
        }

        Set<String> myPermissions = (!isSuperAdmin && !isOrgAdmin) ? permissionService.getEffectivePermissions(currentUser) : Set.of();
        for (UUID roleId : roleIds) {
            Role role = getRoleById(roleId);
            if ("ROLE_SUPER_ADMIN".equals(role.getRoleName()) && !isSuperAdmin) {
                throw new AccessDeniedException("Only Super Admins can assign ROLE_SUPER_ADMIN.");
            }
            if ("ROLE_ORG_ADMIN".equals(role.getRoleName()) && !isSuperAdmin && !isOrgAdmin) {
                throw new AccessDeniedException("Only Super Admins or Org Admins can assign ROLE_ORG_ADMIN.");
            }
            if (!isSuperAdmin && !isOrgAdmin && !myPermissions.containsAll(getEffectivePermissionKeysForRole(role))) {
                throw new AccessDeniedException("Cannot assign a role containing permissions you do not possess.");
            }
        }

        if (companyId != null) {
            final UUID cId = companyId;
            user.getUserRoles().removeIf(ur -> ur.getCompany() != null && ur.getCompany().getId().equals(cId));
        } else {
            user.getUserRoles().removeIf(ur -> ur.getCompany() == null);
        }

        for (UUID roleId : roleIds) {
            Role role = getRoleById(roleId);
            user.getUserRoles().add(UserRole.builder().user(user).role(role).company(company).build());
        }
        userRepository.save(user);
        auditService.logActivity("ROLE_ASSIGNED", "Updated role assignments for user " + user.getEmail(),
                user.getId(), "User", currentUserId, currentOrgId);
        evictUserCache(user.getEmail());
    }

    @Transactional(readOnly = true)
    public List<Role> getAssignedRolesForUser(UUID targetUserId, UUID companyId) {
        User user = userRepository.findById(targetUserId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getOrganization() != null) {
            tenantAccessGuard.assertOrganizationAccess(user.getOrganization().getId(), "User", user.getId());
        }
        if (user.getUserRoles() == null) return Collections.emptyList();
        if (companyId != null) {
            return user.getUserRoles().stream()
                    .filter(ur -> ur.getCompany() != null && ur.getCompany().getId().equals(companyId))
                    .map(UserRole::getRole)
                    .collect(Collectors.toList());
        }
        return user.getUserRoles().stream()
                .filter(ur -> ur.getCompany() == null)
                .map(UserRole::getRole)
                .collect(Collectors.toList());
    }

    private void evictUserCache(String email) {
        Cache cache = cacheManager.getCache("users");
        if (cache != null) cache.evict(email);
    }
}
