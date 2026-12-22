package com.ticket.batch.reconciliation;

import com.ticket.notification.domain.port.TelegramBotPort;
import com.ticket.payment.domain.model.PaymentMethod;
import com.ticket.payment.domain.model.PaymentStatus;
import com.ticket.payment.infrastructure.persistence.entity.PaymentJpaEntity;
import com.ticket.payment.infrastructure.persistence.repository.SpringDataPaymentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.scope.context.StepContext;
import org.springframework.batch.core.step.skip.SkipLimitExceededException;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.batch.item.file.FlatFileParseException;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Phase 3: VNPay Spring Batch Reconciliation Unit Tests")
class VnpayReconciliationBatchTest {

    @Mock
    private JobRepository jobRepository;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private SpringDataPaymentRepository paymentRepository;
    @Mock
    private SpringDataReconciliationRunRepository runRepository;
    @Mock
    private SpringDataReconciliationDiscrepancyRepository discrepancyRepository;
    @Mock
    private ObjectProvider<TelegramBotPort> telegramBotPortProvider;
    @Mock
    private TelegramBotPort telegramBotPort;

    private VnpayReconciliationJobConfig createConfig() {
        return new VnpayReconciliationJobConfig(
                jobRepository,
                transactionManager,
                paymentRepository,
                runRepository,
                discrepancyRepository,
                telegramBotPortProvider
        );
    }

    @Test
    @DisplayName("VnpayCsvSkipPolicy skips FlatFileParseException up to limit and fails above limit or non-parse errors")
    void skipPolicy_shouldEnforceLimitAndExceptionType() {
        VnpayCsvSkipPolicy policy = new VnpayCsvSkipPolicy(50);
        FlatFileParseException parseEx = new FlatFileParseException("Bad row", "bad,line");

        assertTrue(policy.shouldSkip(parseEx, 0));
        assertTrue(policy.shouldSkip(parseEx, 49));
        assertThrows(SkipLimitExceededException.class, () -> policy.shouldSkip(parseEx, 50));
        assertFalse(policy.shouldSkip(new IllegalStateException("DB down"), 0));
    }

    @Test
    @DisplayName("Processor & Writer classify MATCHED, STATUS_MISMATCH, AMOUNT_MISMATCH, MISSING_IN_SYSTEM and flag payments")
    void processorAndWriter_shouldClassifyAllCsvOutcomesAndFlagPayments() throws Exception {
        VnpayReconciliationJobConfig config = createConfig();
        ItemProcessor<VnpayStatementRow, ReconciliationOutcome> processor = config.vnpayRowProcessor();
        ItemWriter<ReconciliationOutcome> writer = config.discrepancyItemWriter(10L);

        PaymentJpaEntity matchedPayment = new PaymentJpaEntity();
        matchedPayment.setId(1L);
        matchedPayment.setPaymentReference("PAY-OK");
        matchedPayment.setAmount(BigDecimal.valueOf(250000));
        matchedPayment.setStatus(PaymentStatus.SUCCESS);

        PaymentJpaEntity pendingPayment = new PaymentJpaEntity();
        pendingPayment.setId(2L);
        pendingPayment.setPaymentReference("PAY-LOST-IPN");
        pendingPayment.setAmount(BigDecimal.valueOf(300000));
        pendingPayment.setStatus(PaymentStatus.PENDING);

        PaymentJpaEntity amountMismatchPayment = new PaymentJpaEntity();
        amountMismatchPayment.setId(3L);
        amountMismatchPayment.setPaymentReference("PAY-AMT");
        amountMismatchPayment.setAmount(BigDecimal.valueOf(400000));
        amountMismatchPayment.setStatus(PaymentStatus.SUCCESS);

        when(paymentRepository.findByPaymentReference("PAY-OK")).thenReturn(Optional.of(matchedPayment));
        when(paymentRepository.findByPaymentReference("PAY-LOST-IPN")).thenReturn(Optional.of(pendingPayment));
        when(paymentRepository.findByPaymentReference("PAY-AMT")).thenReturn(Optional.of(amountMismatchPayment));
        when(paymentRepository.findByPaymentReference("PAY-ORPHAN")).thenReturn(Optional.empty());

        ReconciliationOutcome o1 = processor.process(new VnpayStatementRow("PAY-OK", "VNP1", 25000000L, "00", "20261222100000"));
        ReconciliationOutcome o2 = processor.process(new VnpayStatementRow("PAY-LOST-IPN", "VNP2", 30000000L, "00", "20261222100500"));
        ReconciliationOutcome o3 = processor.process(new VnpayStatementRow("PAY-AMT", "VNP3", 35000000L, "00", "20261222101000"));
        ReconciliationOutcome o4 = processor.process(new VnpayStatementRow("PAY-ORPHAN", "VNP4", 15000000L, "00", "20261222101500"));

        assertNotNull(o1);
        assertEquals("MATCHED", o1.discrepancyType());
        assertEquals("STATUS_MISMATCH_PAID_AT_VNPAY", o2.discrepancyType());
        assertEquals("AMOUNT_MISMATCH", o3.discrepancyType());
        assertEquals("MISSING_IN_SYSTEM", o4.discrepancyType());

        when(discrepancyRepository.existsByRunIdAndPaymentReferenceAndDiscrepancyType(eq(10L), anyString(), anyString()))
                .thenReturn(false);

        writer.write(new Chunk<>(List.of(o1, o2, o3, o4)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ReconciliationDiscrepancyJpaEntity>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(discrepancyRepository, times(1)).saveAll(savedCaptor.capture());
        assertEquals(3, savedCaptor.getValue().size());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<Long>> flaggedIdsCaptor = ArgumentCaptor.forClass(Set.class);
        verify(paymentRepository, times(1)).markReconciliationRequiredByIds(flaggedIdsCaptor.capture());
        assertEquals(Set.of(2L, 3L), flaggedIdsCaptor.getValue());
    }

    @Test
    @DisplayName("Step 2 detects SUCCESS VNPAY payments missing from CSV statement (MISSING_AT_VNPAY)")
    void detectMissingAtVnpayTasklet_shouldFlagMissingSuccessPayments(@TempDir Path tempDir) throws Exception {
        Path csvFile = tempDir.resolve("stmt.csv");
        Files.writeString(csvFile, """
                vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate
                PAY-IN-CSV,VNP1,25000000,00,20261222100000
                """);

        PaymentJpaEntity inCsv = new PaymentJpaEntity();
        inCsv.setId(1L);
        inCsv.setPaymentReference("PAY-IN-CSV");
        inCsv.setAmount(BigDecimal.valueOf(250000));
        inCsv.setStatus(PaymentStatus.SUCCESS);

        PaymentJpaEntity missingInCsv = new PaymentJpaEntity();
        missingInCsv.setId(4L);
        missingInCsv.setPaymentReference("PAY-MISSING-CSV");
        missingInCsv.setTransactionId("VNP999");
        missingInCsv.setAmount(BigDecimal.valueOf(500000));
        missingInCsv.setStatus(PaymentStatus.SUCCESS);

        when(paymentRepository.findByPaymentMethodAndStatusAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(
                eq(PaymentMethod.VNPAY), eq(PaymentStatus.SUCCESS), any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(inCsv, missingInCsv)));
        when(discrepancyRepository.existsByRunIdAndPaymentReferenceAndDiscrepancyType(10L, "PAY-MISSING-CSV", "MISSING_AT_VNPAY"))
                .thenReturn(false);

        VnpayReconciliationJobConfig config = createConfig();
        var tasklet = config.detectMissingAtVnpayTasklet(10L, "2026-12-22", csvFile.toString());
        RepeatStatus status = tasklet.execute(mock(StepContribution.class), mock(ChunkContext.class));

        assertEquals(RepeatStatus.FINISHED, status);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ReconciliationDiscrepancyJpaEntity>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(discrepancyRepository).saveAll(savedCaptor.capture());
        assertEquals(1, savedCaptor.getValue().size());
        assertEquals("MISSING_AT_VNPAY", savedCaptor.getValue().get(0).getDiscrepancyType());
        assertEquals("PAY-MISSING-CSV", savedCaptor.getValue().get(0).getPaymentReference());
        verify(paymentRepository).markReconciliationRequiredByIds(Set.of(4L));
    }

    @Test
    @DisplayName("Step 3 finalizes reconciliation run counters and dispatches Telegram alert when discrepancies exist")
    void finalizeTasklet_shouldUpdateRunAndSendTelegramAlert() throws Exception {
        JobExecution jobExec = new JobExecution(100L);
        StepExecution step1 = new StepExecution("reconcileCsvStep", jobExec);
        step1.setReadCount(10);
        step1.setReadSkipCount(1);
        step1.getExecutionContext().putInt(VnpayReconciliationJobConfig.CTX_CSV_MATCHED_COUNT, 8);
        jobExec.addStepExecutions(List.of(step1));
        StepExecution step3 = new StepExecution("finalizeReconciliationStep", jobExec);

        ChunkContext chunkContext = new ChunkContext(new StepContext(step3));

        ReconciliationRunJpaEntity run = ReconciliationRunJpaEntity.builder()
                .id(10L)
                .statementDate(LocalDate.of(2026, 12, 22))
                .fileName("vnpay.csv")
                .fileChecksumSha256("abc")
                .storagePath("/tmp/vnpay.csv")
                .triggeredBy("admin")
                .status("RUNNING")
                .build();

        when(discrepancyRepository.countByRunId(10L)).thenReturn(2);
        when(runRepository.markCompletedIfRunningByExecution(
                eq(10L), eq(100L), eq(10), eq(8), eq(2), eq(1), any(LocalDateTime.class)))
                .thenReturn(1);
        when(runRepository.findById(10L)).thenReturn(Optional.of(run));
        when(telegramBotPortProvider.getIfAvailable()).thenReturn(telegramBotPort);

        VnpayReconciliationJobConfig config = createConfig();
        RepeatStatus res = config.finalizeReconciliationTasklet(10L).execute(mock(StepContribution.class), chunkContext);

        assertEquals(RepeatStatus.FINISHED, res);
        verify(runRepository).markCompletedIfRunningByExecution(
                eq(10L), eq(100L), eq(10), eq(8), eq(2), eq(1), any(LocalDateTime.class));
        verify(telegramBotPort, times(1)).sendAlertToAdmins(contains("2 giao dịch lệch/thiếu"));
    }

    @Test
    @DisplayName("ISSUE-002: Explicit VNPay status mapping rejects SUCCESS+non-00, PENDING+non-00, REFUNDED, blank code, and txnNo mismatch")
    void processor_shouldMapAllPaymentStatusAndVnpayResponseCodeCombinationsDeterministically() throws Exception {
        VnpayReconciliationJobConfig config = createConfig();
        ItemProcessor<VnpayStatementRow, ReconciliationOutcome> processor = config.vnpayRowProcessor();

        PaymentJpaEntity successPay = new PaymentJpaEntity();
        successPay.setId(11L);
        successPay.setPaymentReference("PAY-SUCCESS");
        successPay.setTransactionId("VNP-11");
        successPay.setAmount(BigDecimal.valueOf(250000));
        successPay.setStatus(PaymentStatus.SUCCESS);

        PaymentJpaEntity failedPay = new PaymentJpaEntity();
        failedPay.setId(12L);
        failedPay.setPaymentReference("PAY-FAILED");
        failedPay.setAmount(BigDecimal.valueOf(250000));
        failedPay.setStatus(PaymentStatus.FAILED);

        PaymentJpaEntity pendingPay = new PaymentJpaEntity();
        pendingPay.setId(13L);
        pendingPay.setPaymentReference("PAY-PENDING");
        pendingPay.setAmount(BigDecimal.valueOf(250000));
        pendingPay.setStatus(PaymentStatus.PENDING);

        PaymentJpaEntity refundedPay = new PaymentJpaEntity();
        refundedPay.setId(14L);
        refundedPay.setPaymentReference("PAY-REFUNDED");
        refundedPay.setTransactionId("VNP-14");
        refundedPay.setAmount(BigDecimal.valueOf(250000));
        refundedPay.setStatus(PaymentStatus.REFUNDED);

        when(paymentRepository.findByPaymentReference("PAY-SUCCESS")).thenReturn(Optional.of(successPay));
        when(paymentRepository.findByPaymentReference("PAY-FAILED")).thenReturn(Optional.of(failedPay));
        when(paymentRepository.findByPaymentReference("PAY-PENDING")).thenReturn(Optional.of(pendingPay));
        when(paymentRepository.findByPaymentReference("PAY-REFUNDED")).thenReturn(Optional.of(refundedPay));
        when(paymentRepository.findByPaymentReference("PAY-MISSING")).thenReturn(Optional.empty());

        // SUCCESS + 00 + matching amount + matching txnNo -> MATCHED
        assertEquals("MATCHED", processor.process(new VnpayStatementRow("PAY-SUCCESS", "VNP-11", 25000000L, "00", "20261222100000")).discrepancyType());
        // SUCCESS + 00 + mismatched txnNo -> TRANSACTION_NO_MISMATCH
        assertEquals("TRANSACTION_NO_MISMATCH", processor.process(new VnpayStatementRow("PAY-SUCCESS", "VNP-OTHER", 25000000L, "00", "20261222100000")).discrepancyType());
        // CRITICAL ISSUE-002: SUCCESS + non-00 -> STATUS_MISMATCH_UNPAID_AT_VNPAY (never MATCHED)
        assertEquals("STATUS_MISMATCH_UNPAID_AT_VNPAY", processor.process(new VnpayStatementRow("PAY-SUCCESS", "VNP-11", 25000000L, "24", "20261222100000")).discrepancyType());
        // SUCCESS + blank code -> STATUS_MISMATCH_UNPAID_AT_VNPAY
        assertEquals("STATUS_MISMATCH_UNPAID_AT_VNPAY", processor.process(new VnpayStatementRow("PAY-SUCCESS", "VNP-11", 25000000L, "", "20261222100000")).discrepancyType());

        // FAILED + 00 -> STATUS_MISMATCH_PAID_AT_VNPAY; FAILED + non-00 -> MATCHED
        assertEquals("STATUS_MISMATCH_PAID_AT_VNPAY", processor.process(new VnpayStatementRow("PAY-FAILED", "VNP-12", 25000000L, "00", "20261222100000")).discrepancyType());
        assertEquals("MATCHED", processor.process(new VnpayStatementRow("PAY-FAILED", "VNP-12", 25000000L, "24", "20261222100000")).discrepancyType());

        // PENDING + 00 -> STATUS_MISMATCH_PAID_AT_VNPAY; PENDING + non-00 -> PENDING_WITH_VNPAY_FAILURE
        assertEquals("STATUS_MISMATCH_PAID_AT_VNPAY", processor.process(new VnpayStatementRow("PAY-PENDING", "VNP-13", 25000000L, "00", "20261222100000")).discrepancyType());
        assertEquals("PENDING_WITH_VNPAY_FAILURE", processor.process(new VnpayStatementRow("PAY-PENDING", "VNP-13", 25000000L, "24", "20261222100000")).discrepancyType());

        // REFUNDED + 00 -> REFUND_VERIFICATION_REQUIRED; REFUNDED + non-00 -> STATUS_MISMATCH_UNPAID_AT_VNPAY
        assertEquals("REFUND_VERIFICATION_REQUIRED", processor.process(new VnpayStatementRow("PAY-REFUNDED", "VNP-14", 25000000L, "00", "20261222100000")).discrepancyType());
        assertEquals("STATUS_MISMATCH_UNPAID_AT_VNPAY", processor.process(new VnpayStatementRow("PAY-REFUNDED", "VNP-14", 25000000L, "24", "20261222100000")).discrepancyType());

        // Missing payment + 00 -> MISSING_IN_SYSTEM; + non-00 -> MATCHED; + blank -> INVALID_VNPAY_RESPONSE_CODE
        assertEquals("MISSING_IN_SYSTEM", processor.process(new VnpayStatementRow("PAY-MISSING", "VNP-99", 25000000L, "00", "20261222100000")).discrepancyType());
        assertEquals("MATCHED", processor.process(new VnpayStatementRow("PAY-MISSING", "VNP-99", 25000000L, "24", "20261222100000")).discrepancyType());
        assertEquals("INVALID_VNPAY_RESPONSE_CODE", processor.process(new VnpayStatementRow("PAY-MISSING", "VNP-99", 25000000L, "", "20261222100000")).discrepancyType());

        // Processor must never mutate payment status or call save
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("ISSUE-001: matchedCount is independent of Step 2 MISSING_AT_VNPAY discrepancies")
    void finalizeTasklet_shouldKeepMatchedCountIndependentFromStep2Discrepancies() throws Exception {
        JobExecution jobExec = new JobExecution(200L);
        StepExecution step1 = new StepExecution("reconcileCsvStep", jobExec);
        step1.setReadCount(12); // 10 MATCHED + 2 CSV discrepancies
        step1.setReadSkipCount(0);
        step1.getExecutionContext().putInt("csvMatchedCount", 10);
        jobExec.addStepExecutions(List.of(step1));
        StepExecution step3 = new StepExecution("finalizeReconciliationStep", jobExec);

        ChunkContext chunkContext = new ChunkContext(new StepContext(step3));

        ReconciliationRunJpaEntity run = ReconciliationRunJpaEntity.builder()
                .id(20L)
                .statementDate(LocalDate.of(2026, 12, 22))
                .fileName("vnpay.csv")
                .fileChecksumSha256("def")
                .storagePath("/tmp/vnpay.csv")
                .triggeredBy("admin")
                .status("RUNNING")
                .build();

        // 2 CSV discrepancies + 5 Step 2 MISSING_AT_VNPAY = 7 total discrepancies
        when(discrepancyRepository.countByRunId(20L)).thenReturn(7);
        when(runRepository.markCompletedIfRunningByExecution(
                eq(20L), eq(200L), eq(12), eq(10), eq(7), eq(0), any(LocalDateTime.class)))
                .thenReturn(1);

        VnpayReconciliationJobConfig config = createConfig();
        config.finalizeReconciliationTasklet(20L).execute(mock(StepContribution.class), chunkContext);

        verify(runRepository).markCompletedIfRunningByExecution(
                eq(20L), eq(200L), eq(12), eq(10), eq(7), eq(0), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("ISSUE-007: beforeJob rejects stale owner, finalize rejects stale execution, and afterJob uses execution CAS")
    void jobListenerAndFinalize_shouldEnforceAtomicFencing() throws Exception {
        VnpayReconciliationJobConfig config = createConfig();
        var listener = config.reconciliationJobListener();

        org.springframework.batch.core.JobParameters staleParams = new org.springframework.batch.core.JobParametersBuilder()
                .addLong("runId", 50L)
                .addString("dispatchOwner", "stale-token", false)
                .toJobParameters();
        JobExecution staleExec = new JobExecution(500L, staleParams);

        when(runRepository.transitionQueuedToRunningIfOwnerValid(eq(50L), eq("stale-token"), any(LocalDateTime.class), eq(500L)))
                .thenReturn(0);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> listener.beforeJob(staleExec));
        assertTrue(ex.getMessage().contains("STALE_DISPATCH_OWNER"));

        staleExec.setStatus(org.springframework.batch.core.BatchStatus.FAILED);
        staleExec.addFailureException(ex);
        listener.afterJob(staleExec);
        verify(runRepository).markFailedIfRunningByExecution(eq(50L), eq(500L), any(LocalDateTime.class), anyString());
        verify(runRepository, never()).save(any());

        StepExecution step3 = new StepExecution("finalizeReconciliationStep", staleExec);
        ChunkContext chunkContext = new ChunkContext(new StepContext(step3));
        when(discrepancyRepository.countByRunId(50L)).thenReturn(1);
        when(runRepository.markCompletedIfRunningByExecution(
                eq(50L), eq(500L), eq(0), eq(0), eq(1), eq(0), any(LocalDateTime.class)))
                .thenReturn(0);

        assertThrows(IllegalStateException.class,
                () -> config.finalizeReconciliationTasklet(50L).execute(mock(StepContribution.class), chunkContext));
        verify(telegramBotPort, never()).sendAlertToAdmins(anyString());
    }

    @Test
    @DisplayName("ADD-001: Step 2 pagination uses deterministic ORDER BY id ASC")
    void detectMissingAtVnpayTasklet_shouldUseDeterministicIdAscSorting(@TempDir Path tempDir) throws Exception {
        Path csvFile = tempDir.resolve("stmt.csv");
        Files.writeString(csvFile, "vnp_TxnRef,vnp_TransactionNo,vnp_Amount,vnp_ResponseCode,vnp_PayDate\n");

        when(paymentRepository.findByPaymentMethodAndStatusAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(
                eq(PaymentMethod.VNPAY), eq(PaymentStatus.SUCCESS), any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        VnpayReconciliationJobConfig config = createConfig();
        config.detectMissingAtVnpayTasklet(30L, "2026-12-22", csvFile.toString())
                .execute(mock(StepContribution.class), mock(ChunkContext.class));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(paymentRepository).findByPaymentMethodAndStatusAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(
                eq(PaymentMethod.VNPAY), eq(PaymentStatus.SUCCESS), any(LocalDateTime.class), any(LocalDateTime.class), pageableCaptor.capture());

        org.springframework.data.domain.Sort.Order idOrder = pageableCaptor.getValue().getSort().getOrderFor("id");
        assertNotNull(idOrder, "Step 2 pagination must sort by id");
        assertEquals(org.springframework.data.domain.Sort.Direction.ASC, idOrder.getDirection());
    }

    @Test
    @DisplayName("ISSUE-003: Converts Asia/Ho_Chi_Minh statement date window [start, end) to UTC/local storage timezone")
    void toStorageWindow_shouldConvertVnStatementDateToStorageTimezone() {
        LocalDate date = LocalDate.of(2026, 12, 22);

        LocalDateTime[] utcWindow = VnpayReconciliationJobConfig.toStorageWindow(date, java.time.ZoneOffset.UTC);
        assertEquals(LocalDateTime.of(2026, 12, 21, 17, 0, 0), utcWindow[0]);
        assertEquals(LocalDateTime.of(2026, 12, 22, 17, 0, 0), utcWindow[1]);

        LocalDateTime[] vnWindow = VnpayReconciliationJobConfig.toStorageWindow(date, java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        assertEquals(LocalDateTime.of(2026, 12, 22, 0, 0, 0), vnWindow[0]);
        assertEquals(LocalDateTime.of(2026, 12, 23, 0, 0, 0), vnWindow[1]);
    }
}
