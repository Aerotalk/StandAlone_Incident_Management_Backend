package com.grivetyglobals.invoiceiq.security;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.lang.reflect.Parameter;
import java.util.UUID;

/**
 * AUD-003 Defense-in-Depth:
 * Automatically enforces TenantAccessGuard on every @RestController endpoint parameter
 * named companyId or organizationId (UUID) before controller execution.
 */
@Aspect
@Component
@RequiredArgsConstructor
public class TenantParameterGuardAspect {

    private final TenantAccessGuard tenantAccessGuard;

    @Before("within(@org.springframework.web.bind.annotation.RestController *) && !within(com.grivetyglobals.invoiceiq.controller.AuthController) && !within(com.grivetyglobals.invoiceiq.controller.HealthController)")
    public void verifyTenantParameters(JoinPoint joinPoint) {
        if (!(joinPoint.getSignature() instanceof MethodSignature ms)) {
            return;
        }
        Parameter[] params = ms.getMethod().getParameters();
        Object[] args = joinPoint.getArgs();
        String controllerName = joinPoint.getTarget().getClass().getSimpleName();

        for (int i = 0; i < params.length && i < args.length; i++) {
            if (!(args[i] instanceof UUID uuidValue)) {
                continue;
            }
            String paramName = resolveParamName(params[i]);
            if ("companyId".equalsIgnoreCase(paramName)) {
                tenantAccessGuard.assertCompanyAccess(uuidValue, controllerName, uuidValue);
            } else if ("organizationId".equalsIgnoreCase(paramName) || "orgId".equalsIgnoreCase(paramName)) {
                tenantAccessGuard.assertOrganizationAccess(uuidValue, controllerName, uuidValue);
            }
        }
    }

    private String resolveParamName(Parameter p) {
        RequestParam rp = p.getAnnotation(RequestParam.class);
        if (rp != null && !rp.value().isBlank()) return rp.value();
        if (rp != null && !rp.name().isBlank()) return rp.name();
        PathVariable pv = p.getAnnotation(PathVariable.class);
        if (pv != null && !pv.value().isBlank()) return pv.value();
        if (pv != null && !pv.name().isBlank()) return pv.name();
        return p.getName();
    }
}
