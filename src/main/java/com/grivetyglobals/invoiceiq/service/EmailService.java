package com.grivetyglobals.invoiceiq.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AUD-001 (ISO A.8.11, A.8.15 / SOC 2 CC6.1):
 * Email dispatch stub. Never prints plaintext verification or password-reset tokens to stdout/logs.
 */
@Service
@Slf4j
public class EmailService {

    public void sendVerificationEmail(String to, String token) {
        log.info("email_dispatched type=EMAIL_VERIFICATION recipientDomain={} tokenPresent={}",
                extractDomain(to), token != null && !token.isBlank());
    }

    public void sendPasswordResetEmail(String to, String token) {
        log.info("email_dispatched type=PASSWORD_RESET recipientDomain={} tokenPresent={}",
                extractDomain(to), token != null && !token.isBlank());
    }

    private String extractDomain(String email) {
        if (email == null) return "unknown";
        int at = email.indexOf('@');
        return (at >= 0 && at < email.length() - 1) ? email.substring(at + 1) : "redacted";
    }
}
