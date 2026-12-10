package com.grivetyglobals.invoiceiq.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Set;

/**
 * AUD-005 (ISO A.8.26 / SOC 2 CC6.6):
 * Enforces CSRF protection on ALL state-changing requests (POST, PUT, PATCH, DELETE),
 * including multipart/form-data uploads, whenever cookie-based auth is used.
 * Requires either:
 *   1. Double-submit cookie match: XSRF-TOKEN cookie == X-XSRF-TOKEN header, OR
 *   2. Custom non-simple XHR header: X-Requested-With: XMLHttpRequest
 * Pure Authorization: Bearer requests without auth cookies are exempt.
 */
@Component
public class CsrfProtectionFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
    private static final Set<String> PUBLIC_UNAUTHENTICATED_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/forgot-password",
            "/api/auth/reset-password",
            "/api/auth/setup-super-admin"
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String method = request.getMethod();
        String uri = request.getRequestURI();

        if (SAFE_METHODS.contains(method.toUpperCase()) || PUBLIC_UNAUTHENTICATED_PATHS.contains(uri)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Pure Bearer-token API clients without auth cookies are not vulnerable to browser cookie CSRF
        String authHeader = request.getHeader("Authorization");
        boolean hasAuthCookie = hasCookie(request, "access_token") || hasCookie(request, "refresh_token");
        if (authHeader != null && authHeader.startsWith("Bearer ") && !hasAuthCookie) {
            filterChain.doFilter(request, response);
            return;
        }

        // Validate custom non-simple header OR matching double-submit XSRF token
        String requestedWith = request.getHeader("X-Requested-With");
        boolean validXhrHeader = "XMLHttpRequest".equalsIgnoreCase(requestedWith);

        String xsrfCookie = getCookieValue(request, "XSRF-TOKEN");
        String xsrfHeader = request.getHeader("X-XSRF-TOKEN");
        boolean validDoubleSubmit = xsrfCookie != null && !xsrfCookie.isBlank()
                && xsrfHeader != null && !xsrfHeader.isBlank()
                && MessageDigest.isEqual(
                        xsrfCookie.getBytes(StandardCharsets.UTF_8),
                        xsrfHeader.getBytes(StandardCharsets.UTF_8));

        if (!validXhrHeader && !validDoubleSubmit) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            String cid = MDC.get("correlationId") != null ? MDC.get("correlationId") : "";
            response.getWriter().write("{\"errorCode\":\"CSRF_VALIDATION_FAILED\",\"message\":\"Missing or invalid CSRF protection header/token.\",\"timestamp\":\""
                    + Instant.now() + "\",\"correlationId\":\"" + cid + "\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean hasCookie(HttpServletRequest request, String name) {
        return getCookieValue(request, name) != null;
    }

    private String getCookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
