package com.grivetyglobals.invoiceiq.security;

import com.grivetyglobals.invoiceiq.entity.Company;
import com.grivetyglobals.invoiceiq.entity.Organization;
import com.grivetyglobals.invoiceiq.entity.User;
import com.grivetyglobals.invoiceiq.entity.ticket.KnowledgeBaseArticle;
import com.grivetyglobals.invoiceiq.entity.ticket.ServiceCatalog;
import com.grivetyglobals.invoiceiq.entity.ticket.Ticket;
import com.grivetyglobals.invoiceiq.repository.CompanyRepository;
import com.grivetyglobals.invoiceiq.repository.OrganizationRepository;
import com.grivetyglobals.invoiceiq.repository.UserRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.KBRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.ServiceCatalogRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.TicketRepository;
import com.grivetyglobals.invoiceiq.service.AuditLogWriter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * ISO 27001 & SOC 2 Automated Security Verification Suite for Standalone Incident Management.
 * Covers: Security Headers (AUD-012), CSRF on JSON & multipart (AUD-005), RBAC Denial (AUD-002),
 * Cross-Tenant IDOR/BOLA on Company, Ticket, Service Catalog & KB (AUD-003),
 * 15m JWT TTL & Disabled Bootstrap (AUD-008/013), Refresh Rotation & Reuse Detection (AUD-008),
 * 5-Attempt Account Lockout (AUD-009), File Upload Validation (AUD-004),
 * AES-GCM Encryption at Rest (AUD-007), TOTP MFA (AUD-009), and Audit Log PII Masking (AUD-011).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityComplianceIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private TotpService totpService;
    @Autowired private UserRepository userRepository;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private ServiceCatalogRepository serviceCatalogRepository;
    @Autowired private TicketRepository ticketRepository;
    @Autowired private KBRepository kbRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void securityHeadersArePresentOnResponses() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-ID"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().exists("Permissions-Policy"));
    }

    @Test
    void jwtExpiryIs15MinutesAndBootstrapIsDisabled() throws Exception {
        User admin = userRepository.findByEmail("admin@demo-incidents.local").orElseThrow();
        String jwt = jwtUtil.generateToken(admin);
        Date exp = jwtUtil.extractExpiration(jwt);
        long ttlMs = exp.getTime() - System.currentTimeMillis();
        assertThat(ttlMs).isGreaterThan(0).isLessThanOrEqualTo(900_000L + 5_000L);

        // AUD-013: /api/auth/setup-super-admin disabled by default
        mockMvc.perform(post("/api/auth/setup-super-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"evil\",\"email\":\"evil@test.local\",\"password\":\"StrongPass@2026!\"}"))
                .andExpect(status().isForbidden());

        // AUD-013: /api/auth/me requires authentication
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void csrfBlocksCookieMutationsIncludingMultipartWithoutHeaderOrToken() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@demo-incidents.local\",\"password\":\"IncidentAdmin@2026!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie accessCookie = loginResult.getResponse().getCookie("access_token");
        Cookie xsrfCookie = loginResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(accessCookie).isNotNull();
        assertThat(xsrfCookie).isNotNull();
        assertThat(accessCookie.getMaxAge()).isLessThanOrEqualTo(900);

        // JSON mutation WITHOUT CSRF header/token MUST be blocked (AUD-005)
        Company company = companyRepository.findAll().stream()
                .filter(c -> "ACME-ITSM-01".equals(c.getCompanyCode()))
                .findFirst().orElseThrow();
        mockMvc.perform(post("/api/admin/service-catalog")
                        .param("companyId", company.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .cookie(accessCookie)
                        .content("{\"name\":\"Blocked CSRF Service\",\"tier\":\"TIER_2\"}"))
                .andExpect(status().isForbidden());

        // Multipart upload WITHOUT CSRF header/token MUST be blocked (AUD-005)
        MockMultipartFile safeTxt = new MockMultipartFile("file", "incident-log.txt", "text/plain", "log-line".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/admin/files/upload")
                        .file(safeTxt)
                        .param("module", "tickets")
                        .cookie(accessCookie))
                .andExpect(status().isForbidden());

        // Malicious HTML file -> blocked by AUD-004 (422)
        MockMultipartFile maliciousHtml = new MockMultipartFile("file", "xss.html", "text/html", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/admin/files/upload")
                        .file(maliciousHtml)
                        .param("module", "tickets")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(accessCookie))
                .andExpect(status().isUnprocessableEntity());

        // Path traversal module name -> blocked by AUD-004 (422)
        mockMvc.perform(multipart("/api/admin/files/upload")
                        .file(safeTxt)
                        .param("module", "../../etc")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(accessCookie))
                .andExpect(status().isUnprocessableEntity());

        // Valid upload with double-submit X-XSRF-TOKEN succeeds
        mockMvc.perform(multipart("/api/admin/files/upload")
                        .file(safeTxt)
                        .param("module", "tickets")
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .cookie(accessCookie, xsrfCookie))
                .andExpect(status().isOk());
    }

    @Test
    void rbacDeniesPortalUserFromTicketDeleteCatalogManageKbManageAndAuditLogs() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@demo-incidents.local\",\"password\":\"IncidentUser@2026!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie userCookie = loginResult.getResponse().getCookie("access_token");
        assertThat(userCookie).isNotNull();

        Company company = companyRepository.findAll().stream()
                .filter(c -> "ACME-ITSM-01".equals(c.getCompanyCode()))
                .findFirst().orElseThrow();
        List<Ticket> companyTickets = ticketRepository.findByCompanyIdOrderByCreatedAtDesc(company.getId());
        assertThat(companyTickets).isNotEmpty();
        Ticket sampleTicket = companyTickets.get(0);

        // Portal user CAN view tickets & service catalog (has ticket.view, ticket.catalog.view)
        mockMvc.perform(get("/api/admin/tickets")
                        .param("companyId", company.getId().toString())
                        .cookie(userCookie))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/service-catalog")
                        .param("companyId", company.getId().toString())
                        .cookie(userCookie))
                .andExpect(status().isOk());

        // Portal user CAN create a ticket without needing a Service Catalog FK (has ticket.create)
        mockMvc.perform(post("/api/admin/tickets")
                        .param("companyId", company.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(userCookie)
                        .content("{\"shortDescription\":\"Portal user test incident\",\"priority\":\"3 - Moderate\",\"state\":\"New\"}"))
                .andExpect(status().isOk());

        // Portal user lacks ticket.delete -> 403
        mockMvc.perform(delete("/api/admin/tickets/" + sampleTicket.getId())
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(userCookie))
                .andExpect(status().isForbidden());

        // Portal user lacks ticket.catalog.manage -> 403
        mockMvc.perform(post("/api/admin/service-catalog")
                        .param("companyId", company.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(userCookie)
                        .content("{\"name\":\"Unauthorized Catalog Item\",\"tier\":\"TIER_1\"}"))
                .andExpect(status().isForbidden());

        // Portal user lacks ticket.kb.manage -> 403
        mockMvc.perform(post("/api/admin/kb")
                        .param("companyId", company.getId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(userCookie)
                        .content("{\"title\":\"Unauthorized KB\",\"category\":\"Security\",\"content\":\"Blocked\"}"))
                .andExpect(status().isForbidden());

        // Portal user lacks audit.view -> 403
        mockMvc.perform(get("/api/admin/audit-logs").cookie(userCookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void crossTenantAccessIsBlockedWith403AcrossCompanyTicketServiceCatalogAndKb() throws Exception {
        // Create Tenant B Organization, Company, Service Catalog, Ticket & KB
        Organization orgB = organizationRepository.save(Organization.builder()
                .organizationCode("TENANT-B-INC-ORG")
                .organizationName("Tenant B Corp")
                .organizationEmail("orgb@tenantb-incidents.local")
                .organizationPassword(passwordEncoder.encode("TenantB@2026!"))
                .legalName("Tenant B Corp Ltd")
                .status("ACTIVE")
                .build());
        Company companyB = companyRepository.save(Company.builder()
                .organization(orgB)
                .companyCode("TENANT-B-ITSM-01")
                .companyName("Tenant B Service Desk")
                .legalName("Tenant B Service Desk Ltd")
                .email("companyb@tenantb-incidents.local")
                .status("ACTIVE")
                .build());
        ServiceCatalog catalogB = serviceCatalogRepository.save(ServiceCatalog.builder()
                .company(companyB)
                .serviceCode("SVC-TB-01")
                .name("Tenant B Core Payment Service")
                .category("Payments")
                .ownerTeam("Tenant B SRE")
                .tier("TIER_1")
                .status("ACTIVE")
                .build());
        Ticket ticketB = ticketRepository.save(Ticket.builder()
                .company(companyB)
                .ticketNo("INC-TB-0001")
                .serviceCatalog(catalogB)
                .shortDescription("Tenant B confidential incident")
                .priority("1 - Critical")
                .state("New")
                .build());
        KnowledgeBaseArticle kbB = kbRepository.save(KnowledgeBaseArticle.builder()
                .company(companyB)
                .articleNo("KB-TB-0001")
                .title("Tenant B Internal Runbook")
                .category("Security")
                .content("Confidential Tenant B runbook content")
                .status("Published")
                .build());

        // Log in as Tenant A admin
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@demo-incidents.local\",\"password\":\"IncidentAdmin@2026!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie tenantACookie = loginResult.getResponse().getCookie("access_token");

        // Attempting to read Tenant B company, organization, ticket, service-catalog, or KB MUST fail with 403 (AUD-003)
        mockMvc.perform(get("/api/admin/companies/" + companyB.getId()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/organizations/" + orgB.getId()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/tickets").param("companyId", companyB.getId().toString()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/tickets/" + ticketB.getId()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/tickets/" + ticketB.getId())
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/service-catalog").param("companyId", companyB.getId().toString()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/service-catalog/" + catalogB.getId()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/kb/" + kbB.getId()).cookie(tenantACookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshTokenRotationAndReuseDetectionRevokesSessions() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@demo-incidents.local\",\"password\":\"IncidentAdmin@2026!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie refresh1 = loginResult.getResponse().getCookie("refresh_token");
        assertThat(refresh1).isNotNull();

        // First refresh rotates token
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refresh1))
                .andExpect(status().isOk())
                .andReturn();
        Cookie refresh2 = refreshResult.getResponse().getCookie("refresh_token");
        assertThat(refresh2).isNotNull();
        assertThat(refresh2.getValue()).isNotEqualTo(refresh1.getValue());

        // Replaying already-rotated refresh1 triggers reuse detection -> 401 and revokes refresh2!
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refresh1))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .cookie(refresh2))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accountLocksAfterFiveFailedLoginAttempts() throws Exception {
        Organization org = organizationRepository.findByOrganizationCode("DEMO-INCIDENT-ORG").orElseThrow();
        User lockTestUser = userRepository.save(User.builder()
                .username("Lockout Test")
                .email("lockout@demo-incidents.local")
                .password(passwordEncoder.encode("ValidStrongPass@2026!"))
                .emailVerified(true)
                .status("ACTIVE")
                .organization(org)
                .build());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"lockout@demo-incidents.local\",\"password\":\"WrongPassword123!\"}"))
                    .andExpect(status().isUnauthorized());
        }

        // 6th attempt even with CORRECT password MUST return 423 Locked (AUD-009)
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lockout@demo-incidents.local\",\"password\":\"ValidStrongPass@2026!\"}"))
                .andExpect(status().isLocked());

        assertThat(userRepository.findById(lockTestUser.getId()).orElseThrow().isAccountLocked()).isTrue();
    }

    @Test
    void unitSecurityControlsEncryptionTotpAndAuditMasking() {
        // AUD-007: AES-256-GCM encryption at rest produces randomized IV ciphertext
        AesGcmAttributeConverter converter = new AesGcmAttributeConverter();
        String c1 = converter.convertToDatabaseColumn("SENSITIVE-ACCT-9988");
        String c2 = converter.convertToDatabaseColumn("SENSITIVE-ACCT-9988");
        assertThat(c1).startsWith("v1:").isNotEqualTo("SENSITIVE-ACCT-9988").isNotEqualTo(c2);
        assertThat(converter.convertToEntityAttribute(c1)).isEqualTo("SENSITIVE-ACCT-9988");

        // AUD-009: TOTP MFA verification
        String secret = totpService.generateSecret();
        String validCode = totpService.generateCurrentCode(secret);
        assertThat(totpService.verifyCode(secret, validCode)).isTrue();
        assertThat(totpService.verifyCode(secret, "000000")).isFalse();

        // AUD-011: Audit log PII masking
        Map<String, Object> masked = AuditLogWriter.maskSensitiveMap(Map.of(
                "panNumber", "ABCDE1234F",
                "password", "SecretPass@2026!",
                "status", "ACTIVE"
        ));
        assertThat(masked.get("panNumber")).isEqualTo("[REDACTED]");
        assertThat(masked.get("password")).isEqualTo("[REDACTED]");
        assertThat(masked.get("status")).isEqualTo("ACTIVE");
    }
}
