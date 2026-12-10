package com.grivetyglobals.invoiceiq.security;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

/**
 * AUD-022 (ISO A.8.9, A.8.24 / SOC 2 CC6.7):
 * Fails fast on startup if JWT_SECRET or DATA_ENCRYPTION_KEY is missing or weak.
 */
@Slf4j
@Configuration
public class SecuritySecretsValidator {

    private final String jwtSecret;
    private final String encryptionKey;
    private final Environment environment;

    public SecuritySecretsValidator(
            @Value("${jwt.secret:}") String jwtSecret,
            @Value("${security.encryption-key:}") String encryptionKey,
            Environment environment) {
        this.jwtSecret = jwtSecret;
        this.encryptionKey = encryptionKey;
        this.environment = environment;
    }

    @PostConstruct
    public void validateAndInitialize() {
        boolean isProd = Arrays.stream(environment.getActiveProfiles())
                .noneMatch(p -> p.equalsIgnoreCase("test"));

        if (jwtSecret == null || jwtSecret.isBlank() || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "SECURITY STARTUP FAILURE (AUD-022): JWT_SECRET must be configured and at least 32 bytes long.");
        }

        if (isProd && isWeakPlaceholder(jwtSecret)) {
            throw new IllegalStateException(
                    "SECURITY STARTUP FAILURE (AUD-022): JWT_SECRET contains a weak placeholder value.");
        }

        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException(
                    "SECURITY STARTUP FAILURE (AUD-022): DATA_ENCRYPTION_KEY must be configured (32-byte Base64 or >=32-char secret).");
        }

        byte[] keyBytes = deriveAes256Key(encryptionKey);
        AesGcmAttributeConverter.initializeKey(keyBytes);
        log.info("Security secrets validated successfully (JWT HS256 >=256-bit, AES-256-GCM encryption initialized).");
    }

    private byte[] deriveAes256Key(String rawKey) {
        try {
            byte[] decoded = Base64.getDecoder().decode(rawKey.trim());
            if (decoded.length == 32) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
            // Not base64; fall through to raw length check
        }

        byte[] utf8 = rawKey.trim().getBytes(StandardCharsets.UTF_8);
        if (utf8.length < 32) {
            throw new IllegalStateException(
                    "SECURITY STARTUP FAILURE (AUD-022): DATA_ENCRYPTION_KEY must decode to 32 bytes or be at least 32 characters.");
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(utf8);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to derive AES-256 key", e);
        }
    }

    private boolean isWeakPlaceholder(String secret) {
        String lower = secret.toLowerCase();
        return lower.contains("changeme") || lower.equals("secret") || lower.startsWith("your-secret");
    }
}
