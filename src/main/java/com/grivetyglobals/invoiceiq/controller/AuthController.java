package com.grivetyglobals.invoiceiq.controller;

import com.grivetyglobals.invoiceiq.dto.*;
import com.grivetyglobals.invoiceiq.exception.UnauthorizedException;
import com.grivetyglobals.invoiceiq.security.JwtUtil;
import com.grivetyglobals.invoiceiq.security.TokenHashUtil;
import com.grivetyglobals.invoiceiq.service.AuthService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/**
 * AUD-005, AUD-008, AUD-009, AUD-010, AUD-013, AUD-019:
 * Hardened authentication controller with 15m access cookies, rotated refresh cookies,
 * double-submit XSRF-TOKEN cookie, gated bootstrap, explicit auth enforcement, and TOTP MFA.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final JwtUtil jwtUtil;

    @Value("${security.cookie-secure:true}")
    private boolean cookieSecure;

    @Value("${security.cookie-same-site:Lax}")
    private String cookieSameSite;

    @Value("${jwt.refresh-expiry-ms:604800000}")
    private long refreshExpiryMs;

    @Value("${app.allow-bootstrap:false}")
    private boolean allowBootstrap;

    @Value("${app.bootstrap-token:}")
    private String bootstrapToken;

    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> issueCsrfToken(HttpServletResponse response) {
        String xsrf = issueXsrfCookie(response);
        return ResponseEntity.ok(Map.of("csrfToken", xsrf));
    }

    /**
     * AUD-013: Gated behind APP_ALLOW_BOOTSTRAP=true AND matching X-Bootstrap-Token header.
     */
    @PostMapping("/setup-super-admin")
    public ResponseEntity<Map<String, String>> setupSuperAdmin(
            @RequestHeader(value = "X-Bootstrap-Token", required = false) String providedToken,
            @Valid @RequestBody RegisterRequest request) {
        if (!allowBootstrap || bootstrapToken == null || bootstrapToken.isBlank()) {
            return ResponseEntity.status(403).body(Map.of("message", "Super Admin bootstrap is disabled."));
        }
        if (providedToken == null || !MessageDigest.isEqual(
                bootstrapToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("Invalid bootstrap token.");
        }
        authService.setupSuperAdmin(request);
        return ResponseEntity.ok(Map.of("message", "Super Admin created successfully."));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthResponse authResponse = authService.login(request);
        if (authResponse.isMfaRequired()) {
            return ResponseEntity.status(202).body(authResponse);
        }
        int accessMaxAge = (int) jwtUtil.getAccessExpirySeconds();
        int refreshMaxAge = (int) Math.max(300L, refreshExpiryMs / 1000L);

        setHttpOnlyCookie(response, "access_token", authResponse.getToken(), accessMaxAge);
        setHttpOnlyCookie(response, "refresh_token", authResponse.getRefreshToken(), refreshMaxAge);
        issueXsrfCookie(response);

        authResponse.setToken(null);
        authResponse.setRefreshToken(null);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refreshToken(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            HttpServletResponse response) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return ResponseEntity.status(401).build();
        }
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken(refreshToken);
        AuthResponse authResponse = authService.refreshToken(request);

        int accessMaxAge = (int) jwtUtil.getAccessExpirySeconds();
        int refreshMaxAge = (int) Math.max(300L, refreshExpiryMs / 1000L);

        setHttpOnlyCookie(response, "access_token", authResponse.getToken(), accessMaxAge);
        setHttpOnlyCookie(response, "refresh_token", authResponse.getRefreshToken(), refreshMaxAge);
        issueXsrfCookie(response);

        authResponse.setToken(null);
        authResponse.setRefreshToken(null);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            HttpServletResponse response) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            LogoutRequest request = new LogoutRequest();
            request.setRefreshToken(refreshToken);
            authService.logout(request);
        }
        clearCookie(response, "access_token", true);
        clearCookie(response, "refresh_token", true);
        clearCookie(response, "XSRF-TOKEN", false);
        return ResponseEntity.ok(Map.of("message", "Successfully logged out"));
    }

    @GetMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@RequestParam String token) {
        authService.verifyEmail(token);
        return ResponseEntity.ok(Map.of("message", "Email successfully verified. You can now log in."));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);
        return ResponseEntity.ok(Map.of("message", "If an account with that email exists, a password reset link has been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(Map.of("message", "Password successfully reset. You can now log in with your new password."));
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/profile")
    public ResponseEntity<MeResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(authService.updateProfile(request));
    }

    @PreAuthorize("isAuthenticated()")
    @PutMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {
        authService.changePassword(request);
        // Revoke active cookies on password change so user re-authenticates cleanly
        clearCookie(response, "access_token", true);
        clearCookie(response, "refresh_token", true);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully. Please sign in again."));
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public ResponseEntity<MeResponse> getMe() {
        return ResponseEntity.ok(authService.getMe());
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/my-companies")
    public ResponseEntity<List<Map<String, Object>>> getMyCompanies() {
        return ResponseEntity.ok(authService.getMyCompanies());
    }

    // AUD-009: TOTP MFA Management Endpoints
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/mfa/setup")
    public ResponseEntity<MfaSetupResponse> setupMfa() {
        return ResponseEntity.ok(authService.setupMfa());
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/mfa/verify")
    public ResponseEntity<Map<String, Object>> verifyMfa(@Valid @RequestBody MfaVerifyRequest request) {
        authService.verifyAndEnableMfa(request.getCode());
        return ResponseEntity.ok(Map.of("mfaEnabled", true, "message", "MFA enabled successfully."));
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/mfa/disable")
    public ResponseEntity<Map<String, Object>> disableMfa(@Valid @RequestBody MfaVerifyRequest request) {
        authService.disableMfa(request.getCode());
        return ResponseEntity.ok(Map.of("mfaEnabled", false, "message", "MFA disabled successfully."));
    }

    private void setHttpOnlyCookie(HttpServletResponse response, String name, String value, int maxAge) {
        Cookie cookie = new Cookie(name, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(cookieSecure);
        cookie.setPath("/");
        cookie.setMaxAge(maxAge);
        cookie.setAttribute("SameSite", cookieSameSite);
        response.addCookie(cookie);
    }

    private String issueXsrfCookie(HttpServletResponse response) {
        String xsrfToken = TokenHashUtil.generateSecureToken(32);
        Cookie cookie = new Cookie("XSRF-TOKEN", xsrfToken);
        cookie.setHttpOnly(false); // Readable by frontend JS for double-submit X-XSRF-TOKEN header
        cookie.setSecure(cookieSecure);
        cookie.setPath("/");
        cookie.setMaxAge((int) Math.max(300L, refreshExpiryMs / 1000L));
        cookie.setAttribute("SameSite", cookieSameSite);
        response.addCookie(cookie);
        return xsrfToken;
    }

    private void clearCookie(HttpServletResponse response, String name, boolean httpOnly) {
        Cookie cookie = new Cookie(name, "");
        cookie.setHttpOnly(httpOnly);
        cookie.setSecure(cookieSecure);
        cookie.setPath("/");
        cookie.setMaxAge(0);
        cookie.setAttribute("SameSite", cookieSameSite);
        response.addCookie(cookie);
    }
}
