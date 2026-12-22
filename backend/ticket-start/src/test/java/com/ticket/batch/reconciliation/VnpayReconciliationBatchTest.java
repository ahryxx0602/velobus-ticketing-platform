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

        when(paymentRepository.findByPaymentMethodAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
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
        when(runRepository.findById(10L)).thenReturn(Optional.of(run));
        when(telegramBotPortProvider.getIfAvailable()).thenReturn(telegramBotPort);

        VnpayReconciliationJobConfig config = createConfig();
        RepeatStatus res = config.finalizeReconciliationTasklet(10L).execute(mock(StepContribution.class), chunkContext);

        assertEquals(RepeatStatus.FINISHED, res);
        assertEquals("COMPLETED", run.getStatus());
        assertEquals(10, run.getTotalRows());
        assertEquals(1, run.getSkippedCount());
        assertEquals(2, run.getDiscrepancyCount());
        assertEquals(8, run.getMatchedCount());
        verify(runRepository).save(run);
        verify(telegramBotPort, times(1)).sendAlertToAdmins(contains("2 giao dịch lệch/thiếu"));
    }
}
