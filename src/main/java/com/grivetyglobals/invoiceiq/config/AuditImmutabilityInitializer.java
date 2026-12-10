package com.grivetyglobals.invoiceiq.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * AUD-011 (ISO A.8.15 / SOC 2 CC7.2):
 * Installs a PostgreSQL append-only trigger preventing UPDATE or DELETE on audit_logs.
 * Safely skips on non-PostgreSQL databases (such as H2 in unit tests).
 */
@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class AuditImmutabilityInitializer implements ApplicationRunner {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("postgresql")) {
                log.debug("Skipping PostgreSQL audit_logs immutability trigger on database={}", product);
                return;
            }
            jdbcTemplate.execute("""
                    CREATE OR REPLACE FUNCTION prevent_audit_log_mutation()
                    RETURNS trigger AS $$
                    BEGIN
                        RAISE EXCEPTION 'audit_logs table is append-only (ISO 27001 A.8.15 / SOC 2 CC7.2)';
                    END;
                    $$ LANGUAGE plpgsql;
                    """);
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS trg_audit_logs_immutable ON audit_logs;");
            jdbcTemplate.execute("""
                    CREATE TRIGGER trg_audit_logs_immutable
                    BEFORE UPDATE OR DELETE ON audit_logs
                    FOR EACH ROW EXECUTE FUNCTION prevent_audit_log_mutation();
                    """);
            log.info("Installed append-only immutability trigger on PostgreSQL audit_logs table.");
        } catch (Exception e) {
            log.warn("Could not install PostgreSQL audit_logs immutability trigger: {}", e.getMessage());
        }
    }
}
