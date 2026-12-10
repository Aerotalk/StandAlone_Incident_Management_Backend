package com.grivetyglobals.invoiceiq.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * AUD-001 (ISO A.8.11, A.8.15 / SOC 2 CC6.1):
 * Asynchronous notification dispatcher. Never logs plaintext reset tokens, invite links, or PII.
 */
@Service
@Slf4j
public class NotificationService {

    @Async
    public void sendPasswordResetEmail(String to, String resetToken) {
        log.info("notification_dispatched type=PASSWORD_RESET recipientDomain={} tokenPresent={}",
                extractDomain(to), resetToken != null && !resetToken.isBlank());
    }

    @Async
    public void sendWelcomeEmail(String to, String name) {
        log.info("notification_dispatched type=WELCOME recipientDomain={}", extractDomain(to));
    }

    @Async
    public void sendEmployeeInviteEmail(String to, String inviteLink) {
        log.info("notification_dispatched type=USER_INVITE recipientDomain={} linkPresent={}",
                extractDomain(to), inviteLink != null && !inviteLink.isBlank());
    }

    private String extractDomain(String email) {
        if (email == null) return "unknown";
        int at = email.indexOf('@');
        return (at >= 0 && at < email.length() - 1) ? email.substring(at + 1) : "redacted";
    }
}
