package com.grivetyglobals.invoiceiq.config;

import com.grivetyglobals.invoiceiq.entity.*;
import com.grivetyglobals.invoiceiq.entity.ticket.KnowledgeBaseArticle;
import com.grivetyglobals.invoiceiq.entity.ticket.ServiceCatalog;
import com.grivetyglobals.invoiceiq.entity.ticket.Ticket;
import com.grivetyglobals.invoiceiq.enums.DataScope;
import com.grivetyglobals.invoiceiq.repository.*;
import com.grivetyglobals.invoiceiq.repository.ticket.KBRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.ServiceCatalogRepository;
import com.grivetyglobals.invoiceiq.repository.ticket.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * AUD-006 & AUD-020:
 * Clean, idempotent Java seeder gated by APP_SEED_DEMO_DATA=true.
 * Boots cleanly on an empty PostgreSQL database with ONLY Core + Incident Management permissions,
 * 1 Demo Org (DEMO-INCIDENT-ORG), 1 Demo Company (ACME-ITSM-01), Demo Admin & Portal User accounts,
 * and realistic Service Catalog, Incident Ticket, and Knowledge Base sample records.
 */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class SandboxDataSeeder implements ApplicationRunner {

    private final PermissionRepository permissionRepository;
    private final PermissionGroupRepository permissionGroupRepository;
    private final PermissionGroupMappingRepository permissionGroupMappingRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionGroupRepository rolePermissionGroupRepository;
    private final OrganizationRepository organizationRepository;
    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final ServiceCatalogRepository serviceCatalogRepository;
    private final TicketRepository ticketRepository;
    private final KBRepository kbRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed-demo-data:true}")
    private boolean seedDemoData;

    @Value("${app.demo-admin-password:IncidentAdmin@2026!}")
    private String demoAdminPassword;

    @Value("${app.demo-user-password:IncidentUser@2026!}")
    private String demoUserPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!seedDemoData) {
            log.info("APP_SEED_DEMO_DATA=false; skipping sandbox demo seeding.");
            return;
        }
        if (organizationRepository.existsByOrganizationCode("DEMO-INCIDENT-ORG")) {
            log.info("Sandbox Incident Management data already initialized; skipping.");
            return;
        }

        log.info("Seeding standalone Incident Management permissions, roles, demo tenant, and sample records...");

        Map<String, Permission> perms = seedCoreAndIncidentPermissions();
        Map<String, PermissionGroup> groups = seedPermissionGroups(perms);

        Role superAdminRole = getOrCreateRole("ROLE_SUPER_ADMIN", true, "System Super Administrator");
        Role orgAdminRole = getOrCreateRole("ROLE_ORG_ADMIN", true, "Organization Administrator");
        Role companyAdminRole = getOrCreateRole("ROLE_COMPANY_ADMIN", true, "Incident Operations Administrator");
        Role portalUserRole = getOrCreateRole("ROLE_EMPLOYEE", true, "Incident Self-Service Portal User");

        for (PermissionGroup g : groups.values()) {
            linkRoleGroup(superAdminRole, g, DataScope.GLOBAL);
            linkRoleGroup(orgAdminRole, g, DataScope.ORGANIZATION);
            if (!"Organization Management".equals(g.getGroupName())) {
                linkRoleGroup(companyAdminRole, g, DataScope.COMPANY);
            }
        }
        if (groups.containsKey("Incident Portal Self-Service")) {
            linkRoleGroup(portalUserRole, groups.get("Incident Portal Self-Service"), DataScope.COMPANY);
        }

        Organization demoOrg = organizationRepository.save(Organization.builder()
                .organizationCode("DEMO-INCIDENT-ORG")
                .organizationName("Acme Cloud Operations")
                .organizationEmail("orgadmin@demo-incidents.local")
                .organizationPassword(passwordEncoder.encode(demoAdminPassword))
                .legalName("Acme Cloud Operations Pvt Ltd")
                .organizationType("PRIVATE_LIMITED")
                .industry("Enterprise IT Services")
                .status("ACTIVE")
                .build());

        Company demoCompany = companyRepository.save(Company.builder()
                .organization(demoOrg)
                .companyCode("ACME-ITSM-01")
                .companyName("Acme ITSM Service Desk")
                .legalName("Acme ITSM Service Desk Pvt Ltd")
                .email("servicedesk@demo-incidents.local")
                .status("ACTIVE")
                .primaryColor("#2563eb")
                .secondaryColor("#1e40af")
                .sidebarColor("#0f172a")
                .build());

        createUserIfMissing("Incident Admin", "admin@demo-incidents.local", demoAdminPassword, demoOrg, demoCompany, List.of(companyAdminRole, orgAdminRole));
        createUserIfMissing("Portal Reporter", "user@demo-incidents.local", demoUserPassword, demoOrg, demoCompany, List.of(portalUserRole));

        // Sample Service Catalog / Affected Applications
        ServiceCatalog ssoService = serviceCatalogRepository.save(ServiceCatalog.builder()
                .company(demoCompany)
                .serviceCode("SVC-IAM-01")
                .name("Identity & SSO Gateway")
                .category("Identity & Access")
                .ownerTeam("IAM Platform SRE")
                .tier("TIER_1")
                .status("ACTIVE")
                .description("Centralized SAML 2.0 / OIDC authentication and TOTP MFA gateway.")
                .build());

        ServiceCatalog apiGateway = serviceCatalogRepository.save(ServiceCatalog.builder()
                .company(demoCompany)
                .serviceCode("SVC-API-02")
                .name("Customer API Gateway")
                .category("Core Infrastructure")
                .ownerTeam("Edge Platform Engineering")
                .tier("TIER_1")
                .status("DEGRADED")
                .description("Primary external REST & webhook ingress gateway with WAF and rate limiting.")
                .build());

        ServiceCatalog vpnService = serviceCatalogRepository.save(ServiceCatalog.builder()
                .company(demoCompany)
                .serviceCode("SVC-NET-03")
                .name("Corporate Zero-Trust VPN")
                .category("Network & Security")
                .ownerTeam("SecOps & Network Engineering")
                .tier("TIER_2")
                .status("ACTIVE")
                .description("WireGuard / ZTNA remote workforce access concentrators across EU and US regions.")
                .build());

        ServiceCatalog helpdeskPortal = serviceCatalogRepository.save(ServiceCatalog.builder()
                .company(demoCompany)
                .serviceCode("SVC-ITSM-04")
                .name("Internal Service Desk Portal")
                .category("Workplace Productivity")
                .ownerTeam("ITSM Operations")
                .tier("TIER_3")
                .status("ACTIVE")
                .description("Self-service ticket intake, runbook search, and SLA dashboard portal.")
                .build());

        // Sample Incidents / Tickets
        ticketRepository.save(Ticket.builder()
                .company(demoCompany)
                .ticketNo("INC-2026-0001")
                .serviceCatalog(apiGateway)
                .shortDescription("Elevated 502 latency spikes on EU-West API Gateway")
                .description("Automated synthetic probes detected p99 latency > 4.2s and intermittent HTTP 502 errors on eu-west-1 ingress pods starting at 08:15 UTC.")
                .module("Ingress")
                .category("Network")
                .subCategory("Load Balancer")
                .assignmentGroup("Edge Platform Engineering")
                .assignedTo("Aarav Mehta")
                .reportedBy("Monitoring Alert")
                .contactEmail("sre-oncall@demo-incidents.local")
                .customerCompany("Acme Enterprise Cloud")
                .organization("Platform Operations")
                .location("EU-West-1")
                .environment("Production")
                .impact("1 - High")
                .urgency("1 - High")
                .priority("1 - Critical")
                .state("In Progress")
                .incidentType("Outage")
                .source("Monitoring Alert")
                .severity("Sev 1")
                .slaPolicy("P1 - 4h Resolution")
                .dueDate(LocalDateTime.now().plusHours(4))
                .businessService("Customer API Gateway")
                .configurationItem("edge-ingress-eu-west-1")
                .isMajorIncident(true)
                .tags("p1,gateway,eu-west,502")
                .workNotes("Shifted 50% traffic to standby cluster while capturing upstream TLS handshake traces.")
                .build());

        ticketRepository.save(Ticket.builder()
                .company(demoCompany)
                .ticketNo("INC-2026-0002")
                .serviceCatalog(ssoService)
                .shortDescription("TOTP MFA token drift reported by remote MacOS clients")
                .description("Several users on corporate laptops report invalid MFA code errors after resuming from hibernation due to NTP sync delay.")
                .module("Authentication")
                .category("Security")
                .subCategory("MFA / TOTP")
                .assignmentGroup("IAM Platform SRE")
                .assignedTo("Priya Nair")
                .reportedBy("Portal Reporter")
                .contactEmail("user@demo-incidents.local")
                .customerCompany("Acme Corporate IT")
                .organization("Workplace Engineering")
                .location("Remote / Global")
                .environment("Production")
                .impact("2 - Medium")
                .urgency("2 - Medium")
                .priority("2 - High")
                .state("New")
                .incidentType("Service Degradation")
                .source("Portal")
                .severity("Sev 2")
                .slaPolicy("P2 - 8h Resolution")
                .dueDate(LocalDateTime.now().plusHours(8))
                .businessService("Identity & SSO Gateway")
                .configurationItem("iam-totp-verifier")
                .isMajorIncident(false)
                .tags("mfa,totp,ntp")
                .build());

        ticketRepository.save(Ticket.builder()
                .company(demoCompany)
                .ticketNo("INC-2026-0003")
                .serviceCatalog(vpnService)
                .shortDescription("Split-tunnel DNS resolution timeout for staging registry")
                .description("Engineers connected via US-East VPN gateway cannot resolve internal container registry hostnames.")
                .module("VPN")
                .category("Network")
                .subCategory("DNS")
                .assignmentGroup("SecOps & Network Engineering")
                .assignedTo("Kabir Rao")
                .reportedBy("DevOps Lead")
                .contactEmail("devops@demo-incidents.local")
                .customerCompany("Acme Engineering")
                .organization("Product Engineering")
                .location("US-East")
                .environment("Staging")
                .impact("3 - Low")
                .urgency("2 - Medium")
                .priority("3 - Moderate")
                .state("Resolved")
                .incidentType("Incident")
                .source("Email")
                .severity("Sev 3")
                .slaPolicy("P3 - 24h Resolution")
                .resolutionCode("Solved (Permanently)")
                .resolutionNotes("Updated CoreDNS forwarder ACL for staging zone and flushed split-tunnel profile.")
                .rootCause("Stale Route53 resolver rule after CIDR expansion.")
                .resolvedOn(LocalDateTime.now().minusHours(2))
                .businessService("Corporate Zero-Trust VPN")
                .configurationItem("vpn-gw-us-east-02")
                .isMajorIncident(false)
                .tags("vpn,dns,staging")
                .build());

        ticketRepository.save(Ticket.builder()
                .company(demoCompany)
                .ticketNo("INC-2026-0004")
                .serviceCatalog(helpdeskPortal)
                .shortDescription("Export button alignment in incident report view")
                .description("Minor layout overlap observed on 1280px screens in the printable incident report header.")
                .module("Portal UI")
                .category("Software")
                .subCategory("UI Defect")
                .assignmentGroup("ITSM Operations")
                .assignedTo("Meera Iyer")
                .reportedBy("Portal Reporter")
                .contactEmail("user@demo-incidents.local")
                .customerCompany("Acme Internal")
                .organization("ITSM Operations")
                .location("Bengaluru")
                .environment("Production")
                .impact("3 - Low")
                .urgency("3 - Low")
                .priority("4 - Low")
                .state("Closed")
                .incidentType("Request")
                .source("Portal")
                .severity("Sev 4")
                .slaPolicy("P4 - 72h Resolution")
                .resolutionCode("Solved (Permanently)")
                .resolutionNotes("Applied responsive flexbox wrapping to report action toolbar.")
                .resolvedOn(LocalDateTime.now().minusDays(1))
                .closedOn(LocalDateTime.now().minusHours(12))
                .closedBy("Incident Admin")
                .businessService("Internal Service Desk Portal")
                .configurationItem("itsm-web-ui")
                .isMajorIncident(false)
                .tags("ui,report")
                .build());

        // Sample Knowledge Base Articles
        kbRepository.save(KnowledgeBaseArticle.builder()
                .company(demoCompany)
                .articleNo("KB-2026-0001")
                .title("Runbook: Mitigating HTTP 502 Spikes on Customer API Gateway")
                .category("Infrastructure")
                .author("Edge Platform Engineering")
                .status("Published")
                .tags("[\"gateway\",\"502\",\"runbook\",\"p1\"]")
                .content("1. Verify regional health checks across ingress clusters.\n2. Inspect upstream connection pool saturation and TLS handshake latencies.\n3. Shift 50% ingress weight to secondary availability zone.\n4. Capture pprof/heap snapshot before rolling restart of degraded pods.\n5. Document timeline and root cause in the Major Incident ticket.")
                .build());

        kbRepository.save(KnowledgeBaseArticle.builder()
                .company(demoCompany)
                .articleNo("KB-2026-0002")
                .title("Troubleshooting TOTP MFA Code Rejections & Clock Skew")
                .category("Security")
                .author("IAM Platform SRE")
                .status("Published")
                .tags("[\"mfa\",\"totp\",\"security\",\"sso\"]")
                .content("TOTP codes rotate every 30 seconds and allow a +/- 1 time step window.\n1. Confirm automatic network time sync (NTP) is enabled on both workstation and mobile authenticator.\n2. Verify the user account is not temporarily locked after 5 failed attempts (15-minute cooldown).\n3. If device was replaced, verify identity out-of-band and re-enroll MFA via Profile -> Security Settings.")
                .build());

        kbRepository.save(KnowledgeBaseArticle.builder()
                .company(demoCompany)
                .articleNo("KB-2026-0003")
                .title("ISO 27001 / SOC 2 Major Incident Escalation & Communication Policy")
                .category("Compliance")
                .author("Information Security Office")
                .status("Published")
                .tags("[\"iso27001\",\"soc2\",\"escalation\",\"policy\"]")
                .content("All Sev 1 / P1 incidents affecting Tier 1 services must be flagged as Major Incidents within 15 minutes.\n- Containment & triage updates are required every 30 minutes.\n- Security incidents involving unauthorized access or data exposure must notify the CISO and Legal within 1 hour.\n- Post-Incident Reviews (PIR) must be completed within 5 business days.")
                .build());

        log.info("Standalone Incident Management sandbox seeding complete (admin: admin@demo-incidents.local, portal user: user@demo-incidents.local).");
    }

    private User createUserIfMissing(String username, String email, String rawPassword,
                                     Organization org, Company company, List<Role> roles) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User u = User.builder()
                    .username(username)
                    .email(email)
                    .password(passwordEncoder.encode(rawPassword))
                    .emailVerified(true)
                    .status("ACTIVE")
                    .organization(org)
                    .company(company)
                    .build();
            for (Role role : roles) {
                u.getUserRoles().add(UserRole.builder().user(u).role(role).company(company).build());
            }
            return userRepository.save(u);
        });
    }

    private Role getOrCreateRole(String name, boolean systemRole, String desc) {
        return roleRepository.findByRoleName(name).orElseGet(() ->
                roleRepository.save(Role.builder()
                        .roleName(name)
                        .systemRole(systemRole)
                        .description(desc)
                        .status("ACTIVE")
                        .build()));
    }

    private Map<String, Permission> seedCoreAndIncidentPermissions() {
        List<String[]> defs = List.of(
                // Core Platform Permissions
                new String[]{"org.create", "Create Organization", "Organization"},
                new String[]{"org.view", "View Organization", "Organization"},
                new String[]{"org.edit", "Edit Organization", "Organization"},
                new String[]{"org.delete", "Delete Organization", "Organization"},
                new String[]{"company.create", "Create Company", "Company"},
                new String[]{"company.view", "View Company", "Company"},
                new String[]{"company.edit", "Edit Company", "Company"},
                new String[]{"company.delete", "Delete Company", "Company"},
                new String[]{"user.create", "Create User", "Users"},
                new String[]{"user.view", "View Users", "Users"},
                new String[]{"user.edit", "Edit User", "Users"},
                new String[]{"user.delete", "Delete User", "Users"},
                new String[]{"role.create", "Create Role", "Roles"},
                new String[]{"role.view", "View Roles", "Roles"},
                new String[]{"role.edit", "Edit Role", "Roles"},
                new String[]{"role.delete", "Delete Role", "Roles"},
                new String[]{"role.assign", "Assign Role", "Roles"},
                new String[]{"permission.view", "View Permissions", "Roles"},
                new String[]{"setting.view", "View Settings", "Settings"},
                new String[]{"setting.edit", "Edit Settings", "Settings"},
                new String[]{"dashboard.view", "View Dashboard", "Dashboard"},
                new String[]{"audit.view", "View Audit Logs", "Compliance"},
                // Incident Management Module Permissions ONLY
                new String[]{"ticket.view", "View Incidents & Tickets", "Incident Management"},
                new String[]{"ticket.create", "Create Incidents & Tickets", "Incident Management"},
                new String[]{"ticket.edit", "Edit & Triage Incidents", "Incident Management"},
                new String[]{"ticket.delete", "Delete Incidents", "Incident Management"},
                new String[]{"ticket.kb.view", "View Knowledge Base", "Incident Management"},
                new String[]{"ticket.kb.manage", "Manage Knowledge Base", "Incident Management"},
                new String[]{"ticket.catalog.view", "View Service Catalog", "Incident Management"},
                new String[]{"ticket.catalog.manage", "Manage Service Catalog", "Incident Management"}
        );
        Map<String, Permission> map = new LinkedHashMap<>();
        for (String[] d : defs) {
            Permission p = permissionRepository.findByPermissionKey(d[0]).orElseGet(() ->
                    permissionRepository.save(Permission.builder()
                            .permissionKey(d[0])
                            .permissionName(d[1])
                            .module(d[2])
                            .description(d[1])
                            .build()));
            map.put(d[0], p);
        }
        return map;
    }

    private Map<String, PermissionGroup> seedPermissionGroups(Map<String, Permission> perms) {
        Map<String, List<String>> groupDefs = new LinkedHashMap<>();
        groupDefs.put("Organization Management", List.of("org.create", "org.view", "org.edit", "org.delete"));
        groupDefs.put("Company Management", List.of("company.create", "company.view", "company.edit", "company.delete", "dashboard.view"));
        groupDefs.put("Role & User Management", List.of("user.create", "user.view", "user.edit", "user.delete", "role.create", "role.view", "role.edit", "role.delete", "role.assign", "permission.view"));
        groupDefs.put("Settings & Compliance", List.of("setting.view", "setting.edit", "audit.view"));
        groupDefs.put("Incident Management Operations", List.of(
                "ticket.view", "ticket.create", "ticket.edit", "ticket.delete",
                "ticket.kb.view", "ticket.kb.manage",
                "ticket.catalog.view", "ticket.catalog.manage"
        ));
        groupDefs.put("Incident Portal Self-Service", List.of(
                "ticket.view", "ticket.create", "ticket.kb.view", "ticket.catalog.view"
        ));

        Map<String, PermissionGroup> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : groupDefs.entrySet()) {
            PermissionGroup group = permissionGroupRepository.findByGroupName(entry.getKey()).orElseGet(() ->
                    permissionGroupRepository.save(PermissionGroup.builder()
                            .groupName(entry.getKey())
                            .description(entry.getKey())
                            .build()));
            for (String key : entry.getValue()) {
                Permission p = perms.get(key);
                if (p != null && permissionGroupMappingRepository.findByPermissionGroupIdAndPermissionId(group.getId(), p.getId()).isEmpty()) {
                    permissionGroupMappingRepository.save(PermissionGroupMapping.builder()
                            .permissionGroup(group)
                            .permission(p)
                            .build());
                }
            }
            result.put(entry.getKey(), group);
        }
        return result;
    }

    private void linkRoleGroup(Role role, PermissionGroup group, DataScope scope) {
        if (rolePermissionGroupRepository.findByRoleIdAndPermissionGroupId(role.getId(), group.getId()).isEmpty()) {
            rolePermissionGroupRepository.save(RolePermissionGroup.builder()
                    .role(role)
                    .permissionGroup(group)
                    .dataScope(scope)
                    .build());
        }
    }
}
