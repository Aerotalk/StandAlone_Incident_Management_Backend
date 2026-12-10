package com.grivetyglobals.invoiceiq.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AUD-009 (ISO A.8.5 / SOC 2 CC6.6):
 * Bucket4j per-IP rate limiting for authentication (default 10 req/min) and general APIs (default 120 req/min).
 */
@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private final int authPerMinute;
    private final int apiPerMinute;
    private final Map<String, Bucket> authBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> apiBuckets = new ConcurrentHashMap<>();

    public RateLimitingFilter(
            @Value("${security.rate-limit.auth-per-minute:10}") int authPerMinute,
            @Value("${security.rate-limit.api-per-minute:120}") int apiPerMinute) {
        this.authPerMinute = Math.max(1, authPerMinute);
        this.apiPerMinute = Math.max(10, apiPerMinute);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getRequestURI();
        if ("/health".equals(path) || "/".equals(path) || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = extractClientIp(request);
        boolean isAuthEndpoint = path.startsWith("/api/auth/login")
                || path.startsWith("/api/auth/forgot-password")
                || path.startsWith("/api/auth/reset-password")
                || path.startsWith("/api/auth/setup-super-admin")
                || path.startsWith("/api/auth/mfa/");

        Bucket bucket = isAuthEndpoint
                ? authBuckets.computeIfAbsent(clientIp, k -> createBucket(authPerMinute))
                : apiBuckets.computeIfAbsent(clientIp, k -> createBucket(apiPerMinute));

        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            response.setHeader("X-Rate-Limit-Remaining", String.valueOf(probe.getRemainingTokens()));
            filterChain.doFilter(request, response);
            return;
        }

        long waitSeconds = Math.max(1L, probe.getNanosToWaitForRefill() / 1_000_000_000L);
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(waitSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String cid = MDC.get("correlationId") != null ? MDC.get("correlationId") : "";
        response.getWriter().write("{\"errorCode\":\"RATE_LIMIT_EXCEEDED\",\"message\":\"Too many requests. Please retry later.\",\"timestamp\":\""
                + Instant.now() + "\",\"correlationId\":\"" + cid + "\"}");
    }

    private Bucket createBucket(int capacityPerMinute) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacityPerMinute)
                .refillGreedy(capacityPerMinute, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    public void clearBuckets() {
        authBuckets.clear();
        apiBuckets.clear();
    }
}
