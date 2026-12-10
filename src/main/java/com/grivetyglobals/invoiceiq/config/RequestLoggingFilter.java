package com.grivetyglobals.invoiceiq.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * AUD-018: Correlation ID (X-Request-ID) propagation into SLF4J MDC and response headers,
 * with sanitized HTTP access logging (no query params, headers, or payloads logged).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String CORRELATION_HEADER = "X-Request-ID";
    public static final String MDC_KEY = "correlationId";
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String incomingId = request.getHeader(CORRELATION_HEADER);
        String correlationId = (incomingId != null && incomingId.matches("^[a-zA-Z0-9._-]{8,64}$"))
                ? incomingId
                : UUID.randomUUID().toString();

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(CORRELATION_HEADER, correlationId);

        long startNanos = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            int status = response.getStatus();
            if (status >= 500) {
                log.error("http_access method={} uri={} status={} durationMs={} correlationId={}",
                        request.getMethod(), request.getRequestURI(), status, durationMs, correlationId);
            } else if (status >= 400) {
                log.warn("http_access method={} uri={} status={} durationMs={} correlationId={}",
                        request.getMethod(), request.getRequestURI(), status, durationMs, correlationId);
            } else {
                log.debug("http_access method={} uri={} status={} durationMs={} correlationId={}",
                        request.getMethod(), request.getRequestURI(), status, durationMs, correlationId);
            }
            MDC.remove(MDC_KEY);
        }
    }
}
