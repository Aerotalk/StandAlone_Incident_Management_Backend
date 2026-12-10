package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.dto.*;
import com.grivetyglobals.invoiceiq.entity.*;
import com.grivetyglobals.invoiceiq.exception.BusinessValidationException;
import com.grivetyglobals.invoiceiq.exception.UnauthorizedException;
import com.grivetyglobals.invoiceiq.repository.*;
import com.grivetyglobals.invoiceiq.security.JwtUtil;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import com.grivetyglobals.invoiceiq.security.TokenHashUtil;
import com.grivetyglobals.invoiceiq.security.TotpService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * AUD-008, AUD-009, AUD-010, AUD-011:
 * Hardened AuthService implementing:
 *  - Account lockout after N failed attempts (15m lock window)
 *  - Refresh Token Rotation with family reuse detection & SHA-256 DB hashing
 *  - SHA-256 hashed verification/reset tokens with 30m reset TTL
 *  - Silent forgotPassword (no user enumeration)
 *  - Session revocation on password change/reset
 *  - TOTP MFA setup/verify/disable + optional admin MFA enforcement
 *  - Security audit events for every auth lifecycle action
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final AuthenticationManager authenticationManager;
    private final EmailService emailService;
    private final PermissionService permissionService;
    private final AuditService auditService;
    private final TotpService totpService;

    @Value("${jwt.refresh-expiry-ms:604800000}")
    private long refreshExpiryMs;

    @Value("${security.max-failed-login-attempts:5}")
    private int maxFailedAttempts;

    @Value("${security.account-lock-duration-minutes:15}")
    private int lockDurationMinutes;

    @Value("${security.password-reset-expiry-minutes:30}")
    private int passwordResetExpiryMinutes;

    @Value("${security.require-admin-mfa:false}")
    private boolean requireAdminMfa;

    @Value("${spring.application.name:IncidentManagement}")
    private String appName;

    @Transactional
    public void setupSuperAdmin(RegisterRequest request) {
        if (userRepository.existsByUserRoles_Role_RoleName("ROLE_SUPER_ADMIN")) {
            throw new BusinessValidationException("A Super Admin already exists in the system.");
        }

        Role superAdminRole = roleRepository.findByRoleName("ROLE_SUPER_ADMIN")
                .orElseGet(() -> roleRepository.save(Role.builder()
                        .roleName("ROLE_SUPER_ADMIN")
                        .systemRole(true)
                        .description("System Super Administrator")
                        .status("ACTIVE")
                        .build()));

        User superAdmin = User.builder()
                .username(request.getUsername())
                .email(request.getEmail().trim().toLowerCase(Locale.ROOT))
                .password(passwordEncoder.encode(request.getPassword()))
                .emailVerified(true)
                .status("ACTIVE")
                .organization(null)
                .build();

        superAdmin.getUserRoles().add(UserRole.builder().user(superAdmin).role(superAdminRole).build());
        User saved = userRepository.save(superAdmin);
        auditService.logSecurityEvent("SUPER_ADMIN_BOOTSTRAPPED", "User", saved.getId(),
                Map.of("email", saved.getEmail()), saved.getId(), null);
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, LockedException.class})
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        Optional<User> optUser = userRepository.findByEmail(email);

        if (optUser.isPresent()) {
            User existing = optUser.get();
            if (existing.isAccountLocked()) {
                if (existing.getLockedUntil() != null && Instant.now().isAfter(existing.getLockedUntil())) {
                    // Auto-unlock expired lock window
                    existing.setAccountLocked(false);
                    existing.setLockedUntil(null);
                    existing.setFailedLoginAttempts(0);
                    userRepository.save(existing);
                } else {
                    auditService.logSecurityEvent("LOGIN_BLOCKED_LOCKED", "User", existing.getId(),
                            Map.of("reason", "account_locked"), existing.getId(), orgIdOf(existing));
                    throw new LockedException("Account is temporarily locked.");
                }
            }
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.getPassword()));
        } catch (AuthenticationException ex) {
            if (optUser.isPresent()) {
                handleFailedLogin(optUser.get());
            } else {
                auditService.logSecurityEvent("LOGIN_FAILURE", "User", null,
                        Map.of("reason", "unknown_account"), null, null);
            }
            throw new BadCredentialsException("Invalid credentials");
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!user.isEmailVerified()) {
            throw new BusinessValidationException("Please verify your email address before logging in.");
        }

        // Enforce TOTP MFA if enabled on user or required for admin roles
        boolean isAdmin = user.getUserRoles().stream()
                .anyMatch(ur -> ur.getRole().getRoleName().contains("ADMIN"));
        if (user.isMfaEnabled()) {
            if (request.getMfaCode() == null || request.getMfaCode().isBlank()) {
                return AuthResponse.builder()
                        .mfaRequired(true)
                        .mfaEnabled(true)
                        .email(user.getEmail())
                        .build();
            }
            if (!totpService.verifyCode(user.getMfaSecret(), request.getMfaCode().trim())) {
                handleFailedLogin(user);
                throw new BadCredentialsException("Invalid MFA code");
            }
        } else if (requireAdminMfa && isAdmin) {
            throw new BusinessValidationException("MFA is required for administrator accounts.");
        }

        // Reset failed login counter & update last login
        user.setFailedLoginAttempts(0);
        user.setAccountLocked(false);
        user.setLockedUntil(null);
        user.setLastLogin(LocalDateTime.now());
        userRepository.save(user);

        auditService.logSecurityEvent("LOGIN_SUCCESS", "User", user.getId(),
                Map.of("mfaUsed", user.isMfaEnabled()), user.getId(), orgIdOf(user));

        return createAuthResponse(user, UUID.randomUUID().toString());
    }

    private void handleFailedLogin(User user) {
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= maxFailedAttempts) {
            user.setAccountLocked(true);
            user.setLockedUntil(Instant.now().plus(lockDurationMinutes, ChronoUnit.MINUTES));
            userRepository.save(user);
            auditService.logSecurityEvent("ACCOUNT_LOCKED", "User", user.getId(),
                    Map.of("failedAttempts", attempts, "lockMinutes", lockDurationMinutes),
                    user.getId(), orgIdOf(user));
        } else {
            userRepository.save(user);
            auditService.logSecurityEvent("LOGIN_FAILURE", "User", user.getId(),
                    Map.of("failedAttempts", attempts), user.getId(), orgIdOf(user));
        }
    }

    /**
     * AUD-008: Refresh Token Rotation with Reuse Detection.
     * Replaying an already-rotated/revoked token revokes ALL sessions for that user.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        String rawToken = request.getRefreshToken();
        if (rawToken == null || rawToken.isBlank()) {
            throw new UnauthorizedException("Invalid refresh token.");
        }
        String hash = TokenHashUtil.sha256Hex(rawToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token."));

        User user = existing.getUser();

        if (existing.isRevoked()) {
            // Replay attack detected: revoke all sessions for this user immediately!
            refreshTokenRepository.revokeAllByUserId(user.getId());
            auditService.logSecurityEvent("TOKEN_REFRESH_REUSE_DETECTED", "User", user.getId(),
                    Map.of("tokenFamily", existing.getTokenFamily()), user.getId(), orgIdOf(user));
            throw new UnauthorizedException("Refresh token reuse detected. All sessions have been revoked.");
        }

        if (existing.getExpiryDate().isBefore(Instant.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new UnauthorizedException("Refresh token expired.");
        }

        if (!user.isAccountNonLocked() || !user.isEnabled()) {
            refreshTokenRepository.revokeAllByUserId(user.getId());
            throw new UnauthorizedException("Account is locked or disabled.");
        }

        // Rotate refresh token within the same family
        String newRawRefresh = TokenHashUtil.generateSecureToken(48);
        String newHash = TokenHashUtil.sha256Hex(newRawRefresh);

        existing.setRevoked(true);
        existing.setReplacedByHash(newHash);
        refreshTokenRepository.save(existing);

        RefreshToken rotated = RefreshToken.builder()
                .user(user)
                .tokenHash(newHash)
                .tokenFamily(existing.getTokenFamily())
                .revoked(false)
                .expiryDate(Instant.now().plusMillis(refreshExpiryMs))
                .build();
        refreshTokenRepository.save(rotated);

        String newJwt = jwtUtil.generateToken(user);
        return AuthResponse.builder()
                .token(newJwt)
                .refreshToken(newRawRefresh)
                .email(user.getEmail())
                .username(user.getActualUsername())
                .mfaEnabled(user.isMfaEnabled())
                .build();
    }

    @Transactional
    public void logout(LogoutRequest request) {
        if (request.getRefreshToken() == null || request.getRefreshToken().isBlank()) return;
        String hash = TokenHashUtil.sha256Hex(request.getRefreshToken());
        refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
            rt.setRevoked(true);
            refreshTokenRepository.save(rt);
            User u = rt.getUser();
            auditService.logSecurityEvent("LOGOUT", "User", u.getId(),
                    Map.of("tokenFamily", rt.getTokenFamily()), u.getId(), orgIdOf(u));
        });
    }

    @Transactional
    public void verifyEmail(String token) {
        String hash = TokenHashUtil.sha256Hex(token);
        VerificationToken vt = verificationTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessValidationException("Invalid or expired verification token."));

        if (vt.getTokenType() != VerificationToken.TokenType.EMAIL_VERIFICATION || vt.getExpiryDate().isBefore(Instant.now())) {
            verificationTokenRepository.delete(vt);
            throw new BusinessValidationException("Invalid or expired verification token.");
        }

        User user = vt.getUser();
        user.setEmailVerified(true);
        userRepository.save(user);
        verificationTokenRepository.delete(vt);
    }

    /**
     * AUD-010: Never throws "User not found" — returns silently to prevent user enumeration.
     * AUD-008/009: Stores SHA-256 hash of token with 30-minute expiry.
     */
    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        Optional<User> optUser = userRepository.findByEmail(email);
        if (optUser.isEmpty()) {
            return; // Silent return prevents user enumeration
        }
        User user = optUser.get();
        verificationTokenRepository.deleteByUserAndTokenType(user, VerificationToken.TokenType.PASSWORD_RESET);

        String rawToken = TokenHashUtil.generateSecureToken(32);
        VerificationToken resetToken = VerificationToken.builder()
                .user(user)
                .tokenHash(TokenHashUtil.sha256Hex(rawToken))
                .tokenType(VerificationToken.TokenType.PASSWORD_RESET)
                .expiryDate(Instant.now().plus(passwordResetExpiryMinutes, ChronoUnit.MINUTES))
                .build();
        verificationTokenRepository.save(resetToken);
        emailService.sendPasswordResetEmail(user.getEmail(), rawToken);
        auditService.logSecurityEvent("PASSWORD_RESET_REQUESTED", "User", user.getId(),
                Map.of("ttlMinutes", passwordResetExpiryMinutes), user.getId(), orgIdOf(user));
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String hash = TokenHashUtil.sha256Hex(request.getToken());
        VerificationToken resetToken = verificationTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessValidationException("Invalid or expired reset token."));

        if (resetToken.getTokenType() != VerificationToken.TokenType.PASSWORD_RESET
                || resetToken.getExpiryDate().isBefore(Instant.now())) {
            verificationTokenRepository.delete(resetToken);
            throw new BusinessValidationException("Invalid or expired reset token.");
        }

        User user = resetToken.getUser();
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setFailedLoginAttempts(0);
        user.setAccountLocked(false);
        user.setLockedUntil(null);
        userRepository.save(user);

        // AUD-008: Revoke all existing sessions on password reset
        refreshTokenRepository.revokeAllByUserId(user.getId());
        verificationTokenRepository.delete(resetToken);

        auditService.logSecurityEvent("PASSWORD_CHANGED", "User", user.getId(),
                Map.of("mechanism", "reset_token", "sessionsRevoked", true), user.getId(), orgIdOf(user));
    }

    private AuthResponse createAuthResponse(User user, String tokenFamily) {
        String jwtToken = jwtUtil.generateToken(user);
        String rawRefreshToken = TokenHashUtil.generateSecureToken(48);

        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(TokenHashUtil.sha256Hex(rawRefreshToken))
                .tokenFamily(tokenFamily)
                .revoked(false)
                .expiryDate(Instant.now().plusMillis(refreshExpiryMs))
                .build();
        refreshTokenRepository.save(refreshToken);

        List<String> roles = user.getUserRoles().stream()
                .map(ur -> ur.getRole().getRoleName())
                .collect(Collectors.toList());
        Set<String> effectivePermissions = permissionService.getEffectivePermissions(user);

        return AuthResponse.builder()
                .token(jwtToken)
                .refreshToken(rawRefreshToken)
                .username(user.getActualUsername())
                .email(user.getEmail())
                .roles(roles)
                .organizationId(user.getOrganization() != null ? user.getOrganization().getId() : null)
                .organizationName(user.getOrganization() != null ? user.getOrganization().getOrganizationName() : null)
                .companyId(user.getCompany() != null ? user.getCompany().getId() : null)
                .companyName(user.getCompany() != null ? user.getCompany().getCompanyName() : null)
                .effectivePermissions(effectivePermissions)
                .profilePhotoId(user.getProfilePhotoId())
                .companyLogoId(user.getCompany() != null ? user.getCompany().getLogoFileId() : null)
                .primaryColor(user.getCompany() != null ? user.getCompany().getPrimaryColor() : null)
                .secondaryColor(user.getCompany() != null ? user.getCompany().getSecondaryColor() : null)
                .sidebarColor(user.getCompany() != null ? user.getCompany().getSidebarColor() : null)
                .mfaEnabled(user.isMfaEnabled())
                .mfaRequired(false)
                .build();
    }

    @Transactional(readOnly = true)
    public MeResponse getMe() {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        List<String> roles = user.getUserRoles().stream()
                .map(ur -> ur.getRole().getRoleName())
                .collect(Collectors.toList());
        Set<String> effectivePermissions = permissionService.getEffectivePermissions(user);

        return MeResponse.builder()
                .id(user.getId())
                .username(user.getActualUsername())
                .email(user.getEmail())
                .roles(roles)
                .organizationId(user.getOrganization() != null ? user.getOrganization().getId() : null)
                .organizationName(user.getOrganization() != null ? user.getOrganization().getOrganizationName() : null)
                .companyId(user.getCompany() != null ? user.getCompany().getId() : null)
                .companyName(user.getCompany() != null ? user.getCompany().getCompanyName() : null)
                .effectivePermissions(effectivePermissions)
                .profilePhotoId(user.getProfilePhotoId())
                .companyLogoId(user.getCompany() != null ? user.getCompany().getLogoFileId() : null)
                .primaryColor(user.getCompany() != null ? user.getCompany().getPrimaryColor() : null)
                .secondaryColor(user.getCompany() != null ? user.getCompany().getSecondaryColor() : null)
                .sidebarColor(user.getCompany() != null ? user.getCompany().getSidebarColor() : null)
                .mfaEnabled(user.isMfaEnabled())
                .build();
    }

    @Transactional
    public MeResponse updateProfile(UpdateProfileRequest request) {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            user.setUsername(request.getUsername().trim());
        }
        if (request.getProfilePhotoId() != null) {
            user.setProfilePhotoId(request.getProfilePhotoId());
        }
        userRepository.save(user);
        return getMe();
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new BusinessValidationException("Current password is incorrect.");
        }
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // AUD-008: Revoke all refresh tokens on password change
        refreshTokenRepository.revokeAllByUserId(user.getId());
        auditService.logSecurityEvent("PASSWORD_CHANGED", "User", user.getId(),
                Map.of("mechanism", "self_service", "sessionsRevoked", true), user.getId(), orgIdOf(user));
    }

    @Transactional
    public MfaSetupResponse setupMfa() {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        String secret = totpService.generateSecret();
        user.setMfaSecret(secret);
        user.setMfaEnabled(false); // Remains disabled until verified
        userRepository.save(user);

        return MfaSetupResponse.builder()
                .secret(secret)
                .otpAuthUri(totpService.buildOtpAuthUri(appName, user.getEmail(), secret))
                .mfaEnabled(false)
                .build();
    }

    @Transactional
    public void verifyAndEnableMfa(String code) {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        if (user.getMfaSecret() == null || !totpService.verifyCode(user.getMfaSecret(), code)) {
            throw new BusinessValidationException("Invalid MFA verification code.");
        }
        user.setMfaEnabled(true);
        userRepository.save(user);
        auditService.logSecurityEvent("MFA_CHANGED", "User", user.getId(),
                Map.of("mfaEnabled", true), user.getId(), orgIdOf(user));
    }

    @Transactional
    public void disableMfa(String code) {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        if (user.isMfaEnabled() && !totpService.verifyCode(user.getMfaSecret(), code)) {
            throw new BusinessValidationException("Invalid MFA verification code.");
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        userRepository.save(user);
        auditService.logSecurityEvent("MFA_CHANGED", "User", user.getId(),
                Map.of("mfaEnabled", false), user.getId(), orgIdOf(user));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMyCompanies() {
        User current = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(current.getId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        Map<UUID, Company> companyMap = new LinkedHashMap<>();
        for (UserRole ur : user.getUserRoles()) {
            if (ur.getCompany() != null) {
                companyMap.putIfAbsent(ur.getCompany().getId(), ur.getCompany());
            }
        }
        if (user.getCompany() != null) {
            companyMap.putIfAbsent(user.getCompany().getId(), user.getCompany());
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Company c : companyMap.values()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", c.getId());
            entry.put("companyName", c.getCompanyName());
            result.add(entry);
        }
        return result;
    }

    private UUID orgIdOf(User u) {
        return u.getOrganization() != null ? u.getOrganization().getId() : null;
    }
}
