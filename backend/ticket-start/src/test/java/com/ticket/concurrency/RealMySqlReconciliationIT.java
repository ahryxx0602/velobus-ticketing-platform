package com.ticket.concurrency;

import com.ticket.TicketApplication;
import com.ticket.batch.reconciliation.ReconciliationJobService;
import com.ticket.batch.reconciliation.ReconciliationRunJpaEntity;
import com.ticket.batch.reconciliation.SpringDataReconciliationDiscrepancyRepository;
import com.ticket.batch.reconciliation.SpringDataReconciliationRunRepository;
import com.ticket.batch.reconciliation.VnpayReconciliationJobConfig;
import com.ticket.payment.domain.model.PaymentMethod;
import com.ticket.payment.domain.model.PaymentStatus;
import com.ticket.payment.infrastructure.persistence.entity.PaymentJpaEntity;
import com.ticket.payment.infrastructure.persistence.repository.SpringDataPaymentRepository;
import com.ticket.shared.exception.ConflictException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = TicketApplication.class)
@ActiveProfiles("test")
@DisplayName("Phase 1 Real MySQL 8.4 Integration Tests: VNPay Reconciliation & Atomic Restart")
class RealMySqlReconciliationIT {

    @Autowired
    private ReconciliationJobService reconciliationJobService;

    @Autowired
    private SpringDataReconciliationRunRepository runRepository;

    @Autowired
    private SpringDataReconciliationDiscrepancyRepository discrepancyRepository;

    @Autowired
    private SpringDataPaymentRepository paymentRepository;

    @Autowired
    @Qualifier(VnpayReconciliationJobConfig.ASYNC_JOB_LAUNCHER)
    private JobLauncher asyncJobLauncher;

    @Autowired
    @Qualifier(VnpayReconciliationJobConfig.JOB_NAME)
    private Job vnpayReconciliationJob;

    @Autowired
    private JobExplorer jobExplorer;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void requireMySql() {
        boolean reachable;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 3307), 1500);
            reachable = true;
        } catch (Exception ex) {
            reachable = false;
        }
        Assumptions.assumeTrue(reachable, "MySQL 8.4 on 127.0.0.1:3307 is required for RealMySqlReconciliationIT");
    }

    @Test
    @DisplayName("Full VNPay batch handles ISSUE-002 mapping, ISSUE-001 counters, ISSUE-003 cross-midnight paymentTime, and ADD-001")
    void fullBatch_shouldVerifyMappingCountersCrossMidnightAndPagination() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        LocalDate stmtDate = LocalDate.of(2026, 12, 22);
        // Convert VN 2026-12-22 00:02 and 01:00 into current JVM/DB storage timezone
        LocalDateTime vn0002 = stmtDate.atStartOfDay(VnpayReconciliationJobConfig.VN_ZONE)
                .plusMinutes(2)
                .withZoneSameInstant(java.time.ZoneId.systemDefault())
                .toLocalDateTime();
        LocalDateTime vn0100 = stmtDate.atStartOfDay(VnpayReconciliationJobConfig.VN_ZONE)
                .plusHours(1)
                .withZoneSameInstant(java.time.ZoneId.systemDefault())
                .toLocalDateTime();
        LocalDateTime vnPrev2355 = stmtDate.atStartOfDay(VnpayReconciliationJobConfig.VN_ZONE)
                .minusMinutes(5)
                .withZoneSameInstant(java.time.ZoneId.systemDefault())
                .toLocalDateTime();

        PaymentJpaEntity pMatch = savePayment("PAY-M-" + tag, "VNP-M-" + tag, BigDecimal.valueOf(100000), PaymentStatus.SUCCESS, vn0100, vn0100);
        PaymentJpaEntity pCross = savePayment("PAY-C-" + tag, "VNP-C-" + tag, BigDecimal.valueOf(200000), PaymentStatus.SUCCESS, vnPrev2355, vn0002);
        PaymentJpaEntity pUnpaid = savePayment("PAY-U-" + tag, "VNP-U-" + tag, BigDecimal.valueOf(300000), PaymentStatus.SUCCESS, vn0100, vn0100);
        PaymentJpaEntity pAmt = savePayment("PAY-A-" + tag, "VNP-A-" + tag, BigDecimal.valueOf(400000), PaymentStatus.SUCCESS, vn0100, vn0100);
        PaymentJpaEntity pMissingInCsv = savePayment("PAY-MISS-" + tag, "VNP-MISS-" + tag, BigDecimal.valueOf(500000), PaymentStatus.SUCCESS, vn0100, vn0100);

        String csv = String.join("\n",
                "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate",
                pMatch.getPaymentReference() + "," + pMatch.getTransactionId() + ",10000000,00,20261222010000",
                pCross.getPaymentReference() + "," + pCross.getTransactionId() + ",20000000,00,20261222000200",
                pUnpaid.getPaymentReference() + "," + pUnpaid.getTransactionId() + ",30000000,24,20261222010000",
                pAmt.getPaymentReference() + "," + pAmt.getTransactionId() + ",35000000,00,20261222010000",
                pAmt.getPaymentReference() + "," + pAmt.getTransactionId() + ",35000000,00,20261222010000",
                "MALFORMED_LINE_WITHOUT_COMMAS"
        ) + "\n";

        MockMultipartFile file = new MockMultipartFile("file", "stmt-" + tag + ".csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        ReconciliationJobService.ReconciliationRunDto submitted = reconciliationJobService.submitReconciliationCsv(file, stmtDate, "it-admin");

        await().atMost(15, TimeUnit.SECONDS).untilAsserted(() -> {
            ReconciliationRunJpaEntity run = runRepository.findById(submitted.id()).orElseThrow();
            assertEquals("COMPLETED", run.getStatus());
        });

        ReconciliationRunJpaEntity completed = runRepository.findById(submitted.id()).orElseThrow();
        assertEquals(5, completed.getTotalRows());
        assertEquals(1, completed.getSkippedCount());
        // 2 MATCHED CSV rows (pMatch, pCross) — NOT reduced by Step 2 MISSING_AT_VNPAY or duplicate AMOUNT_MISMATCH!
        assertEquals(2, completed.getMatchedCount());

        var discrepancies = discrepancyRepository.findByRunIdOrderByIdAsc(completed.getId(), org.springframework.data.domain.PageRequest.of(0, 50)).getContent();
        assertTrue(discrepancies.stream().anyMatch(d -> d.getPaymentReference().equals(pUnpaid.getPaymentReference())
                && "STATUS_MISMATCH_UNPAID_AT_VNPAY".equals(d.getDiscrepancyType())));
        assertTrue(discrepancies.stream().anyMatch(d -> d.getPaymentReference().equals(pMissingInCsv.getPaymentReference())
                && "MISSING_AT_VNPAY".equals(d.getDiscrepancyType())));
        assertFalse(discrepancies.stream().anyMatch(d -> d.getPaymentReference().equals(pCross.getPaymentReference())));

        // Payment status must never be auto-mutated
        PaymentJpaEntity reloadedUnpaid = paymentRepository.findById(pUnpaid.getId()).orElseThrow();
        assertEquals(PaymentStatus.SUCCESS, reloadedUnpaid.getStatus());
        assertTrue(reloadedUnpaid.isReconciliationRequired());
    }

    @Test
    @DisplayName("ISSUE-007: Concurrent restartFailedRun claims exactly once, rejects losers with 409 Conflict, and launches 1 JobExecution")
    void concurrentRestart_shouldClaimOnceAndLaunchSingleExecution(@TempDir Path tempDir) throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        Path csvPath = tempDir.resolve("restart-" + tag + ".csv");
        Files.writeString(csvPath, "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate\n");

        ReconciliationRunJpaEntity failedRun = runRepository.save(ReconciliationRunJpaEntity.builder()
                .statementDate(LocalDate.of(2026, 12, 21))
                .fileName("restart-" + tag + ".csv")
                .fileChecksumSha256(UUID.randomUUID().toString().replace("-", "") + "00000000000000000000000000000000")
                .storagePath(csvPath.toAbsolutePath().toString())
                .triggeredBy("it-admin")
                .status("FAILED")
                .errorMessage("Simulated failure")
                .build());

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger wins = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    reconciliationJobService.restartFailedRun(failedRun.getId());
                    wins.incrementAndGet();
                } catch (ConflictException ex) {
                    conflicts.incrementAndGet();
                }
                return null;
            }));
        }
        ready.await();
        go.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertEquals(1, wins.get(), "Exactly 1 concurrent restart request must win");
        assertEquals(threads - 1, conflicts.get(), "All losing requests must receive ConflictException (409)");

        await().atMost(15, TimeUnit.SECONDS).untilAsserted(() -> {
            ReconciliationRunJpaEntity run = runRepository.findById(failedRun.getId()).orElseThrow();
            assertEquals("COMPLETED", run.getStatus());
            assertNotNull(run.getBatchJobExecutionId());
        });

        Integer execCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM BATCH_JOB_EXECUTION e " +
                "JOIN BATCH_JOB_EXECUTION_PARAMS p ON e.JOB_EXECUTION_ID = p.JOB_EXECUTION_ID " +
                "WHERE p.PARAMETER_NAME = 'runId' AND p.PARAMETER_VALUE = ?",
                Integer.class,
                String.valueOf(failedRun.getId()));
        assertEquals(1, execCount, "Exactly 1 JobExecution must exist for the restarted runId");
    }

    @Test
    @DisplayName("ISSUE-007: Stale QUEUED recovery respects valid lease and stale owner is fenced in beforeJob/afterJob")
    void staleQueuedRecoveryAndBeforeJobFencing_shouldProtectRunState(@TempDir Path tempDir) throws Exception {
        Path csvPath = tempDir.resolve("fence.csv");
        Files.writeString(csvPath, "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate\n");

        ReconciliationRunJpaEntity validLeaseRun = runRepository.save(ReconciliationRunJpaEntity.builder()
                .statementDate(LocalDate.of(2026, 12, 20))
                .fileName("fence-valid.csv")
                .fileChecksumSha256(UUID.randomUUID().toString().replace("-", "") + "11111111111111111111111111111111")
                .storagePath(csvPath.toAbsolutePath().toString())
                .triggeredBy("it-admin")
                .status("QUEUED")
                .dispatchOwner("winner-owner")
                .dispatchLeaseUntil(LocalDateTime.now().plusSeconds(60))
                .build());

        // Recovery racing with valid lease must NOT recover
        assertFalse(reconciliationJobService.recoverStaleQueuedRun(validLeaseRun.getId()));

        // Stale owner attempting to launch must be rejected in beforeJob without overwriting QUEUED
        JobParameters staleParams = new JobParametersBuilder()
                .addLong("runId", validLeaseRun.getId(), true)
                .addString("statementDate", validLeaseRun.getStatementDate().toString(), true)
                .addString("csvPath", validLeaseRun.getStoragePath(), true)
                .addString("fileChecksumSha256", validLeaseRun.getFileChecksumSha256(), true)
                .addString("dispatchOwner", "stale-owner", false)
                .toJobParameters();

        JobExecution staleExec = asyncJobLauncher.run(vnpayReconciliationJob, staleParams);
        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> {
            JobExecution reloaded = jobExplorer.getJobExecution(staleExec.getId());
            assertNotNull(reloaded);
            assertEquals(BatchStatus.FAILED, reloaded.getStatus());
        });

        ReconciliationRunJpaEntity stillQueued = runRepository.findById(validLeaseRun.getId()).orElseThrow();
        assertEquals("QUEUED", stillQueued.getStatus());
        assertEquals("winner-owner", stillQueued.getDispatchOwner());

        // Expired lease with no running execution MUST be recoverable
        ReconciliationRunJpaEntity expiredRun = runRepository.save(ReconciliationRunJpaEntity.builder()
                .statementDate(LocalDate.of(2026, 12, 20))
                .fileName("fence-expired.csv")
                .fileChecksumSha256(UUID.randomUUID().toString().replace("-", "") + "22222222222222222222222222222222")
                .storagePath(csvPath.toAbsolutePath().toString())
                .triggeredBy("it-admin")
                .status("QUEUED")
                .dispatchOwner("dead-owner")
                .dispatchLeaseUntil(LocalDateTime.now().minusSeconds(10))
                .build());

        assertTrue(reconciliationJobService.recoverStaleQueuedRun(expiredRun.getId()));
        ReconciliationRunJpaEntity recovered = runRepository.findById(expiredRun.getId()).orElseThrow();
        assertEquals("FAILED", recovered.getStatus());
        assertNull(recovered.getDispatchOwner());
    }

    private PaymentJpaEntity savePayment(
            String ref,
            String txnId,
            BigDecimal amount,
            PaymentStatus status,
            LocalDateTime createdAt,
            LocalDateTime paymentTime) {
        PaymentJpaEntity p = new PaymentJpaEntity();
        p.setPaymentReference(ref);
        p.setBookingId(99999L);
        p.setAmount(amount);
        p.setCurrency("VND");
        p.setPaymentMethod(PaymentMethod.VNPAY);
        p.setTransactionId(txnId);
        p.setStatus(status);
        p.setPaymentTime(paymentTime);
        PaymentJpaEntity saved = paymentRepository.save(p);
        // Override @PrePersist createdAt in MySQL to simulate cross-midnight creation vs paymentTime
        jdbcTemplate.update("UPDATE payments SET created_at = ? WHERE id = ?", createdAt, saved.getId());
        return saved;
    }
}
