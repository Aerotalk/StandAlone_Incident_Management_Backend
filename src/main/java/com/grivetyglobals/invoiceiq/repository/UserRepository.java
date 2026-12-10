package com.grivetyglobals.invoiceiq.repository;

import com.grivetyglobals.invoiceiq.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
    Optional<User> findByUsername(String username);
    Page<User> findByOrganizationId(UUID organizationId, Pageable pageable);
    long countByOrganizationId(UUID organizationId);

    @Query("SELECT DISTINCT u FROM User u LEFT JOIN u.userRoles ur WHERE u.company.id = :companyId OR ur.company.id = :companyId")
    Page<User> findByCompanyId(@Param("companyId") UUID companyId, Pageable pageable);

    Optional<User> findFirstByCompanyIdAndUserRoles_Role_RoleName(UUID companyId, String roleName);
    boolean existsByUserRoles_Role_RoleName(String roleName);
    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);
}
