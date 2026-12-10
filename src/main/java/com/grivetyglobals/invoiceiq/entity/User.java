package com.grivetyglobals.invoiceiq.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.grivetyglobals.invoiceiq.security.AesGcmAttributeConverter;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "users", indexes = {
    @Index(name = "idx_user_organization", columnList = "organization_id"),
    @Index(name = "idx_user_company", columnList = "company_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@org.hibernate.annotations.BatchSize(size = 20)
@JsonIgnoreProperties(value = {"hibernateLazyInitializer", "handler"}, ignoreUnknown = true)
public class User implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "user_id")
    private UUID id;

    @Column(length = 100, nullable = false)
    private String username;

    @Column(length = 255, nullable = false, unique = true)
    private String email;

    @Column(length = 20)
    private String mobile;

    @JsonIgnore
    @Column(columnDefinition = "TEXT", nullable = false)
    private String password;

    @Builder.Default
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Builder.Default
    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified = false;

    @Builder.Default
    @Column(name = "mfa_enabled", nullable = false)
    private boolean mfaEnabled = false;

    // AUD-007 & AUD-009: Encrypted TOTP secret (AES-256-GCM)
    @JsonIgnore
    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(name = "mfa_secret", length = 512)
    private String mfaSecret;

    @Builder.Default
    @Column(name = "account_locked", nullable = false)
    private boolean accountLocked = false;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login")
    private LocalDateTime lastLogin;

    @Builder.Default
    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts = 0;

    @Column(length = 20)
    private String status;

    @Column(name = "profile_photo_id")
    private UUID profilePhotoId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id")
    private Organization organization;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    @JsonProperty("organizationId")
    public UUID getOrganizationIdForSerialization() {
        return this.organization != null ? this.organization.getId() : null;
    }

    @JsonProperty("organizationId")
    public void setOrganizationIdForSerialization(UUID orgId) {
        if (orgId != null) {
            this.organization = new Organization();
            this.organization.setId(orgId);
        }
    }

    @JsonProperty("companyId")
    public UUID getCompanyIdForSerialization() {
        return this.company != null ? this.company.getId() : null;
    }

    @JsonProperty("companyId")
    public void setCompanyIdForSerialization(UUID companyId) {
        if (companyId != null) {
            this.company = new Company();
            this.company.setId(companyId);
        }
    }

    @JsonIgnore
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private Set<UserApplication> userApplications = new HashSet<>();

    @Transient
    @JsonProperty("effectivePermissions")
    @Builder.Default
    private Set<String> effectivePermissions = new HashSet<>();

    @Transient
    @JsonIgnore
    public Set<Role> getRoles() {
        if (!org.hibernate.Hibernate.isInitialized(this)) {
            return java.util.Collections.emptySet();
        }
        if (userRoles != null && org.hibernate.Hibernate.isInitialized(userRoles)) {
            return userRoles.stream().map(UserRole::getRole).collect(Collectors.toSet());
        }
        return java.util.Collections.emptySet();
    }

    @JsonIgnore
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Builder.Default
    private Set<UserRole> userRoles = new HashSet<>();

    @Override
    @JsonIgnore
    public Collection<? extends GrantedAuthority> getAuthorities() {
        Set<GrantedAuthority> authorities = userRoles.stream()
                .map(userRole -> {
                    String roleName = userRole.getRole().getRoleName();
                    if (!roleName.startsWith("ROLE_")) {
                        roleName = "ROLE_" + roleName;
                    }
                    return new SimpleGrantedAuthority(roleName);
                })
                .collect(Collectors.toSet());

        if (effectivePermissions != null) {
            for (String perm : effectivePermissions) {
                authorities.add(new SimpleGrantedAuthority(perm));
            }
        }
        return authorities;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @JsonIgnore
    public String getActualUsername() {
        return this.username;
    }

    @Override
    @JsonIgnore
    public boolean isAccountNonExpired() {
        return true;
    }

    /**
     * AUD-009: Enforce account_locked and time-bounded lockedUntil.
     */
    @Override
    @JsonIgnore
    public boolean isAccountNonLocked() {
        if (!accountLocked) {
            return true;
        }
        if (lockedUntil != null && Instant.now().isAfter(lockedUntil)) {
            return true; // Lock period expired
        }
        return false;
    }

    @Override
    @JsonIgnore
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    @JsonIgnore
    public boolean isEnabled() {
        return status == null || !"INACTIVE".equalsIgnoreCase(status) && !"SUSPENDED".equalsIgnoreCase(status);
    }
}
