package com.ticket.aop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ticket.audit.AdminAuditLogJpaEntity;
import com.ticket.audit.AdminAuditLogWriter;
import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.exception.BusinessException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Phase 2: AdminAuditAspect Unit Tests (SpEL, Redaction, REQUIRES_NEW, Fail-Safe)")
class Phase2AdminAuditAspectTest {

    @Mock
    private AdminAuditLogWriter auditLogWriter;
    @Mock
    private ObjectProvider<MeterRegistry> meterRegistryProvider;
    @Mock
    private ObjectProvider<ObjectMapper> objectMapperProvider;
    @Mock
    private ProceedingJoinPoint pjp;
    @Mock
    private MethodSignature signature;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("AdminAuditAspect @Order wraps @Transactional and AdminAuditLogWriter uses REQUIRES_NEW")
    void verifyOrderAndRequiresNewPropagation() throws Exception {
        int auditOrder = AdminAuditAspect.class.getAnnotation(Order.class).value();
        int retryOrder = OptimisticLockRetryAspect.class.getAnnotation(Order.class).value();
        assertTrue(retryOrder < auditOrder && auditOrder < Ordered.LOWEST_PRECEDENCE);

        Transactional writerTx = AdminAuditLogWriter.class
                .getMethod("write", AdminAuditLogJpaEntity.class)
                .getAnnotation(Transactional.class);
        assertNotNull(writerTx);
        assertEquals(Propagation.REQUIRES_NEW, writerTx.propagation());
    }

    @Test
    @DisplayName("Records SUCCESS audit log with actor, SpEL resourceId, and redacted sensitive fields")
    void auditSuccess_shouldPersistRedactedSummaryAndResourceId() throws Throwable {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "superadmin",
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );
        when(objectMapperProvider.getIfAvailable(any())).thenReturn(new ObjectMapper());

        String sampleInput = "test-pw-fixture";
        DummyPasswordRequest req = new DummyPasswordRequest(sampleInput, "Reset by ticket #99");
        DummyAdminService target = new DummyAdminService();

        when(pjp.getTarget()).thenReturn(target);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(DummyAdminService.class.getMethod("resetPassword", Long.class, DummyPasswordRequest.class));
        when(pjp.getArgs()).thenReturn(new Object[]{42L, req});
        when(pjp.proceed()).thenReturn(new DummyResult("ROLE_OPS_MANAGER"));

        AdminAuditAspect aspect = new AdminAuditAspect(auditLogWriter, meterRegistryProvider, objectMapperProvider);
        aspect.auditAdminAction(pjp, auditable("USER_PASSWORD_RESET", "USER", "#id", true));

        ArgumentCaptor<AdminAuditLogJpaEntity> captor = ArgumentCaptor.forClass(AdminAuditLogJpaEntity.class);
        verify(auditLogWriter, times(1)).write(captor.capture());

        AdminAuditLogJpaEntity saved = captor.getValue();
        assertEquals("superadmin", saved.getActorUsername());
        assertEquals("ROLE_ADMIN", saved.getActorRoles());
        assertEquals("USER_PASSWORD_RESET", saved.getAction());
        assertEquals("USER", saved.getResourceType());
        assertEquals("42", saved.getResourceId());
        assertEquals("SUCCESS", saved.getOutcome());
        assertNull(saved.getErrorCode());
        assertNotNull(saved.getSummaryJson());
        assertFalse(saved.getSummaryJson().contains(sampleInput), "Sensitive password must be redacted");
        assertTrue(saved.getSummaryJson().contains("[REDACTED]"));
        assertTrue(saved.getSummaryJson().contains("Reset by ticket #99"));
    }

    @Test
    @DisplayName("Records FAILED audit log with BusinessException code and rethrows original exception")
    void auditFailure_shouldRecordFailedOutcomeAndRethrow() throws Throwable {
        when(objectMapperProvider.getIfAvailable(any())).thenReturn(new ObjectMapper());

        DummyAdminService target = new DummyAdminService();
        when(pjp.getTarget()).thenReturn(target);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(DummyAdminService.class.getMethod("approveWithdrawal", Long.class, String.class));
        when(pjp.getArgs()).thenReturn(new Object[]{77L, "note"});
        when(pjp.proceed()).thenThrow(new BusinessException("INSUFFICIENT_LOCKED_BALANCE", "Locked balance too low"));

        AdminAuditAspect aspect = new AdminAuditAspect(auditLogWriter, meterRegistryProvider, objectMapperProvider);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                aspect.auditAdminAction(pjp, auditable("WITHDRAWAL_APPROVE", "WITHDRAWAL", "#withdrawalId", true)));

        assertEquals("INSUFFICIENT_LOCKED_BALANCE", ex.getCode());

        ArgumentCaptor<AdminAuditLogJpaEntity> captor = ArgumentCaptor.forClass(AdminAuditLogJpaEntity.class);
        verify(auditLogWriter, times(1)).write(captor.capture());

        AdminAuditLogJpaEntity saved = captor.getValue();
        assertEquals("FAILED", saved.getOutcome());
        assertEquals("INSUFFICIENT_LOCKED_BALANCE", saved.getErrorCode());
        assertEquals("77", saved.getResourceId());
    }

    @Test
    @DisplayName("Audit persistence failure does not break business operation and increments failure counter")
    void auditWriteFailure_shouldNotFailBusinessOperation() throws Throwable {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        when(objectMapperProvider.getIfAvailable(any())).thenReturn(new ObjectMapper());
        when(meterRegistryProvider.getIfAvailable()).thenReturn(registry);
        doThrow(new RuntimeException("Audit table lock timeout")).when(auditLogWriter).write(any());

        DummyAdminService target = new DummyAdminService();
        when(pjp.getTarget()).thenReturn(target);
        when(pjp.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(DummyAdminService.class.getMethod("approveWithdrawal", Long.class, String.class));
        when(pjp.getArgs()).thenReturn(new Object[]{88L, "ok"});
        when(pjp.proceed()).thenReturn("approved");

        AdminAuditAspect aspect = new AdminAuditAspect(auditLogWriter, meterRegistryProvider, objectMapperProvider);
        Object res = aspect.auditAdminAction(pjp, auditable("WITHDRAWAL_APPROVE", "WITHDRAWAL", "#withdrawalId", false));

        assertEquals("approved", res);
        assertEquals(1.0, registry.counter("velobus.audit.write.failure", "action", "WITHDRAWAL_APPROVE").count());
    }

    private AdminAuditable auditable(String action, String resourceType, String spel, boolean includeSummary) {
        return new AdminAuditable() {
            @Override public Class<AdminAuditable> annotationType() { return AdminAuditable.class; }
            @Override public String action() { return action; }
            @Override public String resourceType() { return resourceType; }
            @Override public String resourceIdSpel() { return spel; }
            @Override public boolean includeSummary() { return includeSummary; }
        };
    }

    record DummyPasswordRequest(String newPassword, String reason) {}
    record DummyResult(String code) {}

    static class DummyAdminService {
        public DummyResult resetPassword(Long id, DummyPasswordRequest request) {
            return new DummyResult("OK");
        }

        public String approveWithdrawal(Long withdrawalId, String note) {
            return "OK";
        }
    }
}
