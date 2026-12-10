package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.entity.AuditLog;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.repository.AuditLogRepository;
import com.grivetyglobals.invoiceiq.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * AUD-011: Comprehensive security & business audit trail service delegating to async AuditLogWriter.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EXPORT_ROWS = 5000;

    private final AuditLogRepository auditLogRepository;
    private final AuditLogWriter auditLogWriter;

    public void logActivity(String action, String description, UUID entityId, String entityName, UUID userId, UUID organizationId) {
        logActivityWithValues(action, entityId, entityName, null,
                description != null ? Map.of("description", description) : null, userId, organizationId);
    }

    public void logSecurityEvent(String action, String entityName, UUID entityId, Map<String, Object> details, UUID userId, UUID organizationId) {
        logActivityWithValues(action, entityId, entityName, null, details, userId, organizationId);
    }

    public void logActivityWithValues(
            String action,
            UUID entityId,
            String entityName,
            Map<String, Object> oldValue,
            Map<String, Object> newValue,
            UUID userId,
            UUID organizationId) {
        String ipAddress = null;
        String userAgent = null;
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                String forwarded = req.getHeader("X-Forwarded-For");
                ipAddress = (forwarded != null && !forwarded.isBlank()) ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
                userAgent = req.getHeader("User-Agent");
            }
        } catch (Exception ignored) {
            // Outside HTTP request thread
        }
        String correlationId = MDC.get("correlationId");
        auditLogWriter.writeAsync(action, entityId, entityName, oldValue, newValue,
                userId, organizationId, ipAddress, userAgent, correlationId);
    }

    public Page<AuditLog> getPaginatedActivity(Pageable pageable) {
        return searchActivity(null, null, null, null, pageable);
    }

    public Page<AuditLog> searchActivity(
            String action,
            String entityName,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            Pageable pageable) {
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        int safeSize = Math.min(Math.max(pageable.getPageSize(), 1), MAX_PAGE_SIZE);
        Pageable capped = PageRequest.of(Math.max(pageable.getPageNumber(), 0), safeSize, pageable.getSort());
        String cleanAction = (action != null && !action.isBlank()) ? action.trim() : null;
        String cleanEntity = (entityName != null && !entityName.isBlank()) ? entityName.trim() : null;
        return auditLogRepository.searchAuditLogs(organizationId, cleanAction, cleanEntity, fromDate, toDate, capped);
    }

    public String exportAuditLogsCsv(String action, String entityName, LocalDateTime fromDate, LocalDateTime toDate) {
        User currentUser = SecurityUtils.getCurrentUser();
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        String cleanAction = (action != null && !action.isBlank()) ? action.trim() : null;
        String cleanEntity = (entityName != null && !entityName.isBlank()) ? entityName.trim() : null;

        List<AuditLog> rows = auditLogRepository.searchForExport(
                organizationId, cleanAction, cleanEntity, fromDate, toDate, PageRequest.of(0, MAX_EXPORT_ROWS));

        logSecurityEvent("DATA_EXPORTED", "AuditLog", null,
                Map.of("format", "CSV", "rowCount", rows.size()), currentUser.getId(), organizationId);

        StringBuilder csv = new StringBuilder("created_at,action,entity_name,entity_id,user_id,organization_id,ip_address,correlation_id\n");
        for (AuditLog r : rows) {
            csv.append(escapeCsv(String.valueOf(r.getCreatedAt()))).append(',')
               .append(escapeCsv(r.getAction())).append(',')
               .append(escapeCsv(r.getEntityName())).append(',')
               .append(escapeCsv(r.getEntityId() != null ? r.getEntityId().toString() : "")).append(',')
               .append(escapeCsv(r.getUserId() != null ? r.getUserId().toString() : "")).append(',')
               .append(escapeCsv(r.getOrganizationId() != null ? r.getOrganizationId().toString() : "")).append(',')
               .append(escapeCsv(r.getIpAddress())).append(',')
               .append(escapeCsv(r.getCorrelationId())).append('\n');
        }
        return csv.toString();
    }

    public List<AuditLog> getRecentActivity() {
        UUID organizationId = SecurityUtils.getCurrentOrganizationId();
        return auditLogRepository.searchAuditLogs(organizationId, null, null, null, null, PageRequest.of(0, 10)).getContent();
    }

    private String escapeCsv(String val) {
        if (val == null) return "";
        // Neutralize CSV formula injection (=, +, -, @)
        String safe = val;
        if (!safe.isEmpty() && ("=+-@\t\r".indexOf(safe.charAt(0)) >= 0)) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
