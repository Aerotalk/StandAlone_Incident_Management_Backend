package com.grivetyglobals.invoiceiq.aspect;

import com.grivetyglobals.invoiceiq.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * AUD-001 & AUD-018 (ISO A.8.11, A.8.15 / SOC 2 CC6.1, C1.1):
 * Strictly non-PII structured API telemetry aspect.
 * NEVER logs request payloads, response bodies, passwords, tokens, cookies, or PII fields.
 */
@Aspect
@Component
public class LoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    @Pointcut("within(@org.springframework.web.bind.annotation.RestController *)")
    public void controllerPointcut() {}

    @Around("controllerPointcut()")
    public Object logControllerAround(ProceedingJoinPoint joinPoint) throws Throwable {
        String handler = joinPoint.getSignature().getDeclaringType().getSimpleName()
                + "." + joinPoint.getSignature().getName();
        String method = "UNKNOWN";
        String path = "UNKNOWN";

        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            method = request.getMethod();
            path = request.getRequestURI();
        }

        String actorId = resolveActorId();
        String correlationId = MDC.get("correlationId");
        long startNanos = System.nanoTime();

        try {
            Object result = joinPoint.proceed();
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            int status = (result instanceof ResponseEntity<?> re) ? re.getStatusCode().value() : 200;

            log.info("api_request method={} path={} handler={} actorId={} status={} durationMs={} correlationId={}",
                    method, path, handler, actorId, status, durationMs, correlationId);
            return result;
        } catch (Throwable ex) {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.warn("api_error method={} path={} handler={} actorId={} exception={} durationMs={} correlationId={}",
                    method, path, handler, actorId, ex.getClass().getSimpleName(), durationMs, correlationId);
            throw ex;
        }
    }

    private String resolveActorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof User user && user.getId() != null) {
            return user.getId().toString();
        }
        return "anonymous";
    }
}
