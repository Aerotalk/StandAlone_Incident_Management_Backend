package com.grivetyglobals.invoiceiq.service;

import com.grivetyglobals.invoiceiq.entity.AuditLog;
import com.grivetyglobals.invoiceiq.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * AUD-011 (ISO A.8.15 / SOC 2 CC7.2):
 * Dedicated Spring bean for true @Async audit log persistence (fixing self-invocation bug)
 * with recursive PII masking of sensitive keys before database write.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogWriter {

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "newpassword", "currentpassword", "secret", "mfasecret", "totp",
            "token", "refreshtoken", "accesstoken", "authorization", "cookie",
            "pan", "pannumber", "aadhaar", "aadhaarnumber", "uan", "pfnumber", "esinumber",
            "passport", "passportnumber", "voterid", "drivinglicense",
            "accountnumber", "bankaccount", "ifsc", "upi", "upiid", "salary", "ctc", "netpay"
    );

    private final AuditLogRepository auditLogRepository;

    @Async("auditTaskExecutor")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void writeAsync(
            String action,
            UUID entityId,
            String entityName,
            Map<String, Object> oldValue,
            Map<String, Object> newValue,
            UUID userId,
            UUID organizationId,
            String ipAddress,
            String userAgent,
            String correlationId) {
        try {
            AuditLog entry = AuditLog.builder()
                    .action(action)
                    .entityId(entityId)
                    .entityName(entityName)
                    .oldValue(maskSensitiveMap(oldValue))
                    .newValue(maskSensitiveMap(newValue))
                    .userId(userId)
                    .organizationId(organizationId)
                    .ipAddress(ipAddress)
                    .userAgent(userAgent)
                    .correlationId(correlationId)
                    .build();
            auditLogRepository.save(entry);
        } catch (Exception ex) {
            log.error("Failed to persist audit log entry action={} entityName={} correlationId={}",
                    action, entityName, correlationId, ex);
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> maskSensitiveMap(Map<String, Object> input) {
        if (input == null) {
            return null;
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (isSensitiveKey(key)) {
                sanitized.put(key, "[REDACTED]");
            } else if (val instanceof Map<?, ?> nested) {
                sanitized.put(key, maskSensitiveMap((Map<String, Object>) nested));
            } else {
                sanitized.put(key, val);
            }
        }
        return sanitized;
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String normalized = key.replaceAll("[_\\-\\s]", "").toLowerCase(Locale.ROOT);
        for (String sensitive : SENSITIVE_KEYS) {
            if (normalized.contains(sensitive)) {
                return true;
            }
        }
        return false;
    }
}
