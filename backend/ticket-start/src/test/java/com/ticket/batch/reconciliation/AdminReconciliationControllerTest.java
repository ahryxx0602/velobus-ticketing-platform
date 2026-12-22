package com.ticket.batch.reconciliation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ticket.identity.infrastructure.security.AdminApiPermissionFilter;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Phase 3: AdminReconciliationController & RBAC Filter Tests")
class AdminReconciliationControllerTest {

    @Mock
    private ReconciliationJobService reconciliationJobService;

    @InjectMocks
    private AdminReconciliationController controller;

    private MockMvc mockMvc;
    private final Principal adminPrincipal = () -> "superadmin";

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("POST /api/v1/admin/payments/reconciliation-jobs returns 202 Accepted")
    void startReconciliationJob_shouldReturnAccepted() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "vnpay-2026-12-22.csv",
                "text/csv",
                "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate\nPAY1,VNP1,10000000,00,20261222100000\n"
                        .getBytes(StandardCharsets.UTF_8)
        );
        ReconciliationJobService.ReconciliationRunDto dto = new ReconciliationJobService.ReconciliationRunDto(
                5L, LocalDate.of(2026, 12, 22), "vnpay-2026-12-22.csv", "sha", "superadmin",
                null, "QUEUED", 0, 0, 0, 0, null, null, null, null
        );
        when(reconciliationJobService.submitReconciliationCsv(any(), eq(LocalDate.of(2026, 12, 22)), eq("superadmin")))
                .thenReturn(dto);

        mockMvc.perform(multipart("/api/v1/admin/payments/reconciliation-jobs")
                        .file(file)
                        .param("statementDate", "2026-12-22")
                        .principal(adminPrincipal))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(5))
                .andExpect(jsonPath("$.data.status").value("QUEUED"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/payments/reconciliation-jobs returns paginated runs")
    void listRuns_shouldReturnPagedRuns() throws Exception {
        ReconciliationJobService.ReconciliationRunDto dto = new ReconciliationJobService.ReconciliationRunDto(
                5L, LocalDate.of(2026, 12, 22), "vnpay.csv", "sha", "superadmin",
                12L, "COMPLETED", 10, 9, 1, 0, null, null, null, null
        );
        when(reconciliationJobService.listRuns(0, 10)).thenReturn(PageResponse.of(List.of(dto), 0, 10, 1));

        mockMvc.perform(get("/api/v1/admin/payments/reconciliation-jobs")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].discrepancyCount").value(1));
    }

    @Test
    @DisplayName("POST /api/v1/admin/payments/reconciliation-jobs/{runId}/restart returns 202 Accepted")
    void restartRun_shouldReturnAccepted() throws Exception {
        ReconciliationJobService.ReconciliationRunDto dto = new ReconciliationJobService.ReconciliationRunDto(
                5L, LocalDate.of(2026, 12, 22), "vnpay.csv", "sha", "superadmin",
                12L, "QUEUED", 0, 0, 0, 0, null, null, null, null
        );
        when(reconciliationJobService.restartFailedRun(5L)).thenReturn(dto);

        mockMvc.perform(post("/api/v1/admin/payments/reconciliation-jobs/5/restart"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("QUEUED"));
    }

    @Test
    @DisplayName("AdminApiPermissionFilter enforces PAYMENT_RECONCILE_RESOLVE for POST and PAYMENT_LIST_VIEW for GET")
    void rbacFilter_shouldEnforceReconciliationPermissions() throws Exception {
        AdminApiPermissionFilter filter = new AdminApiPermissionFilter();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "viewer_only",
                        "N/A",
                        List.of(
                                new SimpleGrantedAuthority("ROLE_ADMIN"),
                                new SimpleGrantedAuthority("CUSTOM_ROLE_FINANCE_VIEWER"),
                                new SimpleGrantedAuthority("PERM_PAYMENT_LIST_VIEW")
                        )
                )
        );

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/api/v1/admin/payments/reconciliation-jobs");
        MockHttpServletResponse getRes = new MockHttpServletResponse();
        filter.doFilter(getReq, getRes, new MockFilterChain());
        assertEquals(200, getRes.getStatus());

        MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/api/v1/admin/payments/reconciliation-jobs");
        MockHttpServletResponse postRes = new MockHttpServletResponse();
        filter.doFilter(postReq, postRes, new MockFilterChain());
        assertEquals(403, postRes.getStatus());

        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ReconciliationJobService rejects binary or duplicate SHA-256 CSV uploads")
    void serviceValidation_shouldRejectInvalidFile() {
        ReconciliationJobService service = new ReconciliationJobService(
                mock(SpringDataReconciliationRunRepository.class),
                mock(SpringDataReconciliationDiscrepancyRepository.class),
                mock(org.springframework.batch.core.launch.JobLauncher.class),
                mock(org.springframework.batch.core.Job.class)
        );

        MockMultipartFile nonCsv = new MockMultipartFile("file", "bad.txt", "text/plain", "hello".getBytes());
        BusinessException extEx = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.submitReconciliationCsv(nonCsv, LocalDate.now(), "admin"));
        assertEquals("INVALID_FILE_EXTENSION", extEx.getCode());

        MockMultipartFile binaryCsv = new MockMultipartFile("file", "bad.csv", "text/csv", new byte[]{1, 0, 2});
        BusinessException binEx = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.submitReconciliationCsv(binaryCsv, LocalDate.now(), "admin"));
        assertEquals("INVALID_CSV_CONTENT", binEx.getCode());
    }

    @Test
    @DisplayName("ADD-002: Re-uploading CSV with same SHA-256 restarts FAILED run after restoring missing file and rejects COMPLETED run")
    void submitReconciliationCsv_shouldRestartFailedRunAndRejectCompletedRun(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        SpringDataReconciliationRunRepository runRepo = mock(SpringDataReconciliationRunRepository.class);
        SpringDataReconciliationDiscrepancyRepository discRepo = mock(SpringDataReconciliationDiscrepancyRepository.class);
        org.springframework.batch.core.launch.JobLauncher jobLauncher = mock(org.springframework.batch.core.launch.JobLauncher.class);
        org.springframework.batch.core.Job job = mock(org.springframework.batch.core.Job.class);

        ReconciliationJobService service = new ReconciliationJobService(runRepo, discRepo, jobLauncher, job);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "storageDir", tempDir.toString());

        byte[] csvBytes = "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate\n".getBytes();
        MockMultipartFile csvFile = new MockMultipartFile("file", "stmt.csv", "text/csv", csvBytes);
        java.nio.file.Path missingStoragePath = tempDir.resolve("missing-old.csv");

        ReconciliationRunJpaEntity failedRun = ReconciliationRunJpaEntity.builder()
                .id(99L)
                .statementDate(LocalDate.of(2026, 12, 22))
                .fileName("stmt.csv")
                .fileChecksumSha256("dummy")
                .storagePath(missingStoragePath.toString())
                .triggeredBy("admin")
                .status("FAILED")
                .build();
        ReconciliationRunJpaEntity queuedRun = ReconciliationRunJpaEntity.builder()
                .id(99L)
                .statementDate(LocalDate.of(2026, 12, 22))
                .fileName("stmt.csv")
                .fileChecksumSha256("dummy")
                .storagePath(missingStoragePath.toString())
                .triggeredBy("admin")
                .status("QUEUED")
                .build();

        when(runRepo.findByFileChecksumSha256(anyString())).thenReturn(java.util.Optional.of(failedRun));
        when(runRepo.claimFailedRunForRestart(eq(99L), anyString(), any(java.time.LocalDateTime.class))).thenReturn(1);
        when(runRepo.findById(99L)).thenReturn(java.util.Optional.of(queuedRun));

        ReconciliationJobService.ReconciliationRunDto dto = service.submitReconciliationCsv(csvFile, LocalDate.of(2026, 12, 22), "admin");
        assertEquals("QUEUED", dto.status());
        org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.exists(missingStoragePath));
        org.mockito.Mockito.verify(jobLauncher, org.mockito.Mockito.times(1)).run(eq(job), any());

        ReconciliationRunJpaEntity completedRun = ReconciliationRunJpaEntity.builder().id(100L).status("COMPLETED").build();
        when(runRepo.findByFileChecksumSha256(anyString())).thenReturn(java.util.Optional.of(completedRun));
        BusinessException dupEx = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.submitReconciliationCsv(csvFile, LocalDate.of(2026, 12, 22), "admin"));
        assertEquals("RECONCILIATION_FILE_ALREADY_PROCESSED", dupEx.getCode());
    }
}
