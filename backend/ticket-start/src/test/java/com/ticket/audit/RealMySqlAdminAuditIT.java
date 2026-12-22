package com.ticket.audit;

import com.ticket.TicketApplication;
import com.ticket.partner.application.usecase.PartnerAdminService;
import com.ticket.shared.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(classes = TicketApplication.class)
@ActiveProfiles("test")
@DisplayName("Phase 2 (P2-REV-03): Real MySQL Spring AOP Proxy + REQUIRES_NEW Audit Trail Integration Suite")
class RealMySqlAdminAuditIT {

    @Autowired
    private PartnerAdminService partnerAdminService;

    @Autowired
    private SpringDataAdminAuditLogRepository auditLogRepository;

    @BeforeAll
    static void checkMySqlReachable() {
        boolean reachable = false;
        String host = System.getenv().getOrDefault("MYSQL_HOST", "127.0.0.1");
        int port = Integer.parseInt(System.getenv().getOrDefault("MYSQL_PORT", "3307"));
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 1500);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "MySQL server must be reachable on " + host + ":" + port + " for RealMySqlAdminAuditIT");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Persists SUCCESS audit log via Spring AOP Proxy on real MySQL")
    void realMySql_auditSuccess_shouldPersistToAdminAuditLogs() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "audit_it_admin",
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );
        long beforeCount = auditLogRepository.findByActionOrderByCreatedAtDesc("GLOBAL_COMMISSION_UPDATE").size();

        partnerAdminService.updateGlobalCommissionRate(BigDecimal.valueOf(10.0));

        List<AdminAuditLogJpaEntity> logs = auditLogRepository.findByActionOrderByCreatedAtDesc("GLOBAL_COMMISSION_UPDATE");
        assertThat(logs.size()).isGreaterThan((int) beforeCount);
        AdminAuditLogJpaEntity latest = logs.get(0);
        assertThat(latest.getActorUsername()).isEqualTo("audit_it_admin");
        assertThat(latest.getOutcome()).isEqualTo("SUCCESS");
        assertThat(latest.getResourceType()).isEqualTo("SETTINGS");
        assertThat(latest.getResourceId()).isEqualTo("COMMISSION_RATE_DEFAULT");
    }

    @Test
    @DisplayName("Persists FAILED audit log via REQUIRES_NEW even when main transaction rolls back")
    void realMySql_auditFailureRollback_shouldStillPersistFailedAuditLog() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "audit_it_admin",
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );
        long missingWithdrawalId = 99999999L;

        BusinessException ex = assertThrows(BusinessException.class,
                () -> partnerAdminService.approveWithdrawal(missingWithdrawalId, 1L, "IT Rollback Audit"));
        assertThat(ex.getCode()).isEqualTo("WITHDRAWAL_NOT_FOUND");

        List<AdminAuditLogJpaEntity> logs = auditLogRepository
                .findByResourceTypeAndResourceIdOrderByCreatedAtDesc("WITHDRAWAL", String.valueOf(missingWithdrawalId));
        assertThat(logs).isNotEmpty();
        AdminAuditLogJpaEntity latest = logs.get(0);
        assertThat(latest.getAction()).isEqualTo("WITHDRAWAL_APPROVE");
        assertThat(latest.getOutcome()).isEqualTo("FAILED");
        assertThat(latest.getErrorCode()).isEqualTo("WITHDRAWAL_NOT_FOUND");
        assertThat(latest.getActorUsername()).isEqualTo("audit_it_admin");
    }
}
