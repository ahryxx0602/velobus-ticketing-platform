package com.ticket.batch.reconciliation;

import com.ticket.notification.domain.port.TelegramBotPort;
import com.ticket.payment.domain.model.PaymentMethod;
import com.ticket.payment.domain.model.PaymentStatus;
import com.ticket.payment.infrastructure.persistence.entity.PaymentJpaEntity;
import com.ticket.payment.infrastructure.persistence.repository.SpringDataPaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.*;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.launch.support.TaskExecutorJobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.scope.context.StepContext;
import org.springframework.batch.core.scope.context.StepSynchronizationManager;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class VnpayReconciliationJobConfig {

    public static final String JOB_NAME = "vnpayReconciliationJob";
    public static final String ASYNC_JOB_LAUNCHER = "vnpayAsyncJobLauncher";
    public static final String CTX_CSV_MATCHED_COUNT = "csvMatchedCount";
    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int CHUNK_SIZE = 100;

    @Bean(name = ASYNC_JOB_LAUNCHER)
    public JobLauncher vnpayAsyncJobLauncher() throws Exception {
        TaskExecutorJobLauncher launcher = new TaskExecutorJobLauncher();
        launcher.setJobRepository(jobRepository);
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("vnpay-reconcile-");
        executor.setVirtualThreads(true);
        launcher.setTaskExecutor(executor);
        launcher.afterPropertiesSet();
        return launcher;
    }

    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;
    private final SpringDataPaymentRepository paymentRepository;
    private final SpringDataReconciliationRunRepository runRepository;
    private final SpringDataReconciliationDiscrepancyRepository discrepancyRepository;
    private final ObjectProvider<TelegramBotPort> telegramBotPortProvider;

    @Bean(name = JOB_NAME)
    public Job vnpayReconciliationJob(
            Step reconcileCsvStep,
            Step detectMissingAtVnpayStep,
            Step finalizeReconciliationStep) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .listener(reconciliationJobListener())
                .start(reconcileCsvStep)
                .next(detectMissingAtVnpayStep)
                .next(finalizeReconciliationStep)
                .build();
    }

    @Bean
    public Step reconcileCsvStep(
            FlatFileItemReader<VnpayStatementRow> vnpayCsvReader,
            ItemProcessor<VnpayStatementRow, ReconciliationOutcome> vnpayRowProcessor,
            ItemWriter<ReconciliationOutcome> discrepancyItemWriter) {
        return new StepBuilder("reconcileCsvStep", jobRepository)
                .<VnpayStatementRow, ReconciliationOutcome>chunk(CHUNK_SIZE, transactionManager)
                .reader(vnpayCsvReader)
                .processor(vnpayRowProcessor)
                .writer(discrepancyItemWriter)
                .faultTolerant()
                .skipPolicy(new VnpayCsvSkipPolicy())
                .listener(csvMatchedCounterListener())
                .listener(new SkipListener<VnpayStatementRow, ReconciliationOutcome>() {
                    @Override
                    public void onSkipInRead(Throwable t) {
                        log.warn("[VNPAY-BATCH] Skipped malformed CSV row: {}", t.getMessage());
                    }
                })
                .build();
    }

    @Bean
    public ItemWriteListener<ReconciliationOutcome> csvMatchedCounterListener() {
        return new ItemWriteListener<>() {
            @Override
            public void afterWrite(Chunk<? extends ReconciliationOutcome> items) {
                long matchedInChunk = items.getItems().stream()
                        .filter(o -> o != null && o.isMatched())
                        .count();
                if (matchedInChunk > 0) {
                    StepContext ctx = StepSynchronizationManager.getContext();
                    if (ctx != null) {
                        ExecutionContext execCtx = ctx.getStepExecution().getExecutionContext();
                        int prev = execCtx.getInt(CTX_CSV_MATCHED_COUNT, 0);
                        execCtx.putInt(CTX_CSV_MATCHED_COUNT, prev + Math.toIntExact(matchedInChunk));
                    }
                }
            }
        };
    }

    @Bean
    @StepScope
    public FlatFileItemReader<VnpayStatementRow> vnpayCsvReader(
            @Value("#{jobParameters['csvPath']}") String csvPath) {
        return new FlatFileItemReaderBuilder<VnpayStatementRow>()
                .name("vnpayCsvReader")
                .resource(new FileSystemResource(csvPath))
                .encoding(StandardCharsets.UTF_8.name())
                .linesToSkip(1)
                .delimited()
                .delimiter(",")
                .names("vnpTxnRef", "vnpTransactionNo", "vnpAmount", "vnpResponseCode", "vnpPayDate")
                .targetType(VnpayStatementRow.class)
                .build();
    }

    @Bean
    @StepScope
    public ItemProcessor<VnpayStatementRow, ReconciliationOutcome> vnpayRowProcessor() {
        return row -> {
            String ref = row.getVnpTxnRef() != null ? row.getVnpTxnRef().trim() : "";
            if (ref.isBlank()) {
                return null; // Filter empty trailing lines
            }
            String respCode = row.getVnpResponseCode() != null ? row.getVnpResponseCode().trim() : "";
            String txnNo = row.getVnpTransactionNo() != null ? row.getVnpTransactionNo().trim() : null;
            BigDecimal vnpayAmountVnd = row.getVnpAmount() != null
                    ? BigDecimal.valueOf(row.getVnpAmount()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            Optional<PaymentJpaEntity> paymentOpt = paymentRepository.findByPaymentReference(ref);
            if (paymentOpt.isEmpty()) {
                if ("00".equals(respCode)) {
                    return outcome("MISSING_IN_SYSTEM", null, ref, txnNo, respCode, null, vnpayAmountVnd);
                }
                if (respCode.isBlank()) {
                    return outcome("INVALID_VNPAY_RESPONSE_CODE", null, ref, txnNo, respCode, null, vnpayAmountVnd);
                }
                return outcome("MATCHED", null, ref, txnNo, respCode, null, vnpayAmountVnd);
            }

            PaymentJpaEntity payment = paymentOpt.get();
            BigDecimal systemAmount = payment.getAmount() != null
                    ? payment.getAmount().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            return switch (payment.getStatus()) {
                case SUCCESS -> {
                    if (!"00".equals(respCode)) {
                        yield outcome("STATUS_MISMATCH_UNPAID_AT_VNPAY", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                    }
                    if (systemAmount.compareTo(vnpayAmountVnd) != 0) {
                        yield outcome("AMOUNT_MISMATCH", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                    }
                    String sysTxnId = payment.getTransactionId() != null ? payment.getTransactionId().trim() : "";
                    if (txnNo != null && !txnNo.isBlank() && !sysTxnId.isBlank() && !txnNo.equals(sysTxnId)) {
                        yield outcome("TRANSACTION_NO_MISMATCH", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                    }
                    yield outcome("MATCHED", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                }
                case PENDING -> "00".equals(respCode)
                        ? outcome("STATUS_MISMATCH_PAID_AT_VNPAY", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd)
                        : outcome("PENDING_WITH_VNPAY_FAILURE", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                case FAILED -> {
                    if ("00".equals(respCode)) {
                        yield outcome("STATUS_MISMATCH_PAID_AT_VNPAY", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                    }
                    if (respCode.isBlank()) {
                        yield outcome("INVALID_VNPAY_RESPONSE_CODE", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                    }
                    yield outcome("MATCHED", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
                }
                case REFUNDED -> "00".equals(respCode)
                        ? outcome("REFUND_VERIFICATION_REQUIRED", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd)
                        : outcome("STATUS_MISMATCH_UNPAID_AT_VNPAY", payment, ref, txnNo, respCode, systemAmount, vnpayAmountVnd);
            };
        };
    }

    private ReconciliationOutcome outcome(
            String discrepancyType,
            PaymentJpaEntity payment,
            String paymentReference,
            String vnpayTransactionNo,
            String vnpayResponseCode,
            BigDecimal systemAmount,
            BigDecimal vnpayAmount) {
        return ReconciliationOutcome.builder()
                .discrepancyType(discrepancyType)
                .paymentId(payment != null ? payment.getId() : null)
                .paymentReference(paymentReference)
                .vnpayTransactionNo(vnpayTransactionNo)
                .systemStatus(payment != null ? payment.getStatus().name() : null)
                .vnpayResponseCode(vnpayResponseCode)
                .systemAmount(systemAmount)
                .vnpayAmount(vnpayAmount)
                .build();
    }

    @Bean
    @StepScope
    public ItemWriter<ReconciliationOutcome> discrepancyItemWriter(
            @Value("#{jobParameters['runId']}") Long runId) {
        return (Chunk<? extends ReconciliationOutcome> chunk) -> {
            List<ReconciliationDiscrepancyJpaEntity> toSave = new ArrayList<>();
            Set<Long> paymentIdsToFlag = new LinkedHashSet<>();
            Set<String> seenKeysInChunk = new HashSet<>();

            for (ReconciliationOutcome outcome : chunk.getItems()) {
                if (outcome == null || outcome.isMatched()) {
                    continue;
                }
                String dedupKey = outcome.paymentReference() + "|" + outcome.discrepancyType();
                if (!seenKeysInChunk.add(dedupKey)) {
                    continue;
                }
                if (!discrepancyRepository.existsByRunIdAndPaymentReferenceAndDiscrepancyType(
                        runId, outcome.paymentReference(), outcome.discrepancyType())) {
                    toSave.add(ReconciliationDiscrepancyJpaEntity.builder()
                            .runId(runId)
                            .paymentId(outcome.paymentId())
                            .paymentReference(outcome.paymentReference())
                            .vnpayTransactionNo(outcome.vnpayTransactionNo())
                            .discrepancyType(outcome.discrepancyType())
                            .systemStatus(outcome.systemStatus())
                            .vnpayResponseCode(outcome.vnpayResponseCode())
                            .systemAmount(outcome.systemAmount())
                            .vnpayAmount(outcome.vnpayAmount())
                            .resolved(false)
                            .build());
                }
                if (outcome.paymentId() != null) {
                    paymentIdsToFlag.add(outcome.paymentId());
                }
            }

            if (!toSave.isEmpty()) {
                discrepancyRepository.saveAll(toSave);
            }
            if (!paymentIdsToFlag.isEmpty()) {
                paymentRepository.markReconciliationRequiredByIds(paymentIdsToFlag);
            }
        };
    }

    @Bean
    public Step detectMissingAtVnpayStep(
            @org.springframework.beans.factory.annotation.Qualifier("detectMissingAtVnpayTasklet") Tasklet detectMissingAtVnpayTasklet) {
        return new StepBuilder("detectMissingAtVnpayStep", jobRepository)
                .tasklet(detectMissingAtVnpayTasklet, transactionManager)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet detectMissingAtVnpayTasklet(
            @Value("#{jobParameters['runId']}") Long runId,
            @Value("#{jobParameters['statementDate']}") String statementDateStr,
            @Value("#{jobParameters['csvPath']}") String csvPath) {
        return (contribution, chunkContext) -> {
            Set<String> csvRefs = loadCsvReferences(Path.of(csvPath));
            LocalDate statementDate = LocalDate.parse(statementDateStr);
            LocalDateTime[] window = toStorageWindow(statementDate, ZoneId.systemDefault());
            LocalDateTime from = window[0];
            LocalDateTime to = window[1];

            int pageIdx = 0;
            Page<PaymentJpaEntity> page;
            do {
                page = paymentRepository.findByPaymentMethodAndStatusAndPaymentTimeGreaterThanEqualAndPaymentTimeLessThan(
                        PaymentMethod.VNPAY,
                        PaymentStatus.SUCCESS,
                        from,
                        to,
                        PageRequest.of(pageIdx, CHUNK_SIZE, Sort.by(Sort.Direction.ASC, "id")));
                List<ReconciliationDiscrepancyJpaEntity> missingEntities = new ArrayList<>();
                Set<Long> paymentIdsToFlag = new LinkedHashSet<>();

                for (PaymentJpaEntity p : page.getContent()) {
                    if (!csvRefs.contains(p.getPaymentReference())
                            && !discrepancyRepository.existsByRunIdAndPaymentReferenceAndDiscrepancyType(
                                    runId, p.getPaymentReference(), "MISSING_AT_VNPAY")) {
                        missingEntities.add(ReconciliationDiscrepancyJpaEntity.builder()
                                .runId(runId)
                                .paymentId(p.getId())
                                .paymentReference(p.getPaymentReference())
                                .vnpayTransactionNo(p.getTransactionId())
                                .discrepancyType("MISSING_AT_VNPAY")
                                .systemStatus(p.getStatus().name())
                                .systemAmount(p.getAmount())
                                .resolved(false)
                                .build());
                        paymentIdsToFlag.add(p.getId());
                    }
                }
                if (!missingEntities.isEmpty()) {
                    discrepancyRepository.saveAll(missingEntities);
                }
                if (!paymentIdsToFlag.isEmpty()) {
                    paymentRepository.markReconciliationRequiredByIds(paymentIdsToFlag);
                }
                pageIdx++;
            } while (page.hasNext());

            return RepeatStatus.FINISHED;
        };
    }

    static LocalDateTime[] toStorageWindow(LocalDate statementDate, ZoneId storageZone) {
        LocalDateTime from = statementDate.atStartOfDay(VN_ZONE).withZoneSameInstant(storageZone).toLocalDateTime();
        LocalDateTime to = statementDate.plusDays(1).atStartOfDay(VN_ZONE).withZoneSameInstant(storageZone).toLocalDateTime();
        return new LocalDateTime[]{from, to};
    }

    @Bean
    public Step finalizeReconciliationStep(
            @org.springframework.beans.factory.annotation.Qualifier("finalizeReconciliationTasklet") Tasklet finalizeReconciliationTasklet) {
        return new StepBuilder("finalizeReconciliationStep", jobRepository)
                .tasklet(finalizeReconciliationTasklet, transactionManager)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet finalizeReconciliationTasklet(@Value("#{jobParameters['runId']}") Long runId) {
        return (contribution, chunkContext) -> {
            JobExecution jobExec = chunkContext.getStepContext().getStepExecution().getJobExecution();
            int totalRead = 0;
            int skipped = 0;
            int matchedCount = 0;
            for (StepExecution stepExec : jobExec.getStepExecutions()) {
                if ("reconcileCsvStep".equals(stepExec.getStepName())) {
                    totalRead = Math.toIntExact(stepExec.getReadCount());
                    skipped = Math.toIntExact(stepExec.getSkipCount());
                    matchedCount = stepExec.getExecutionContext().getInt(CTX_CSV_MATCHED_COUNT, 0);
                }
            }
            int discrepancyCount = discrepancyRepository.countByRunId(runId);
            LocalDateTime completedAt = LocalDateTime.now();

            int updated = runRepository.markCompletedIfRunningByExecution(
                    runId, jobExec.getId(), totalRead, matchedCount, discrepancyCount, skipped, completedAt);
            if (updated == 0) {
                throw new IllegalStateException(
                        "STALE_EXECUTION_ON_FINALIZE: runId=" + runId + ", jobExecutionId=" + jobExec.getId());
            }

            if (discrepancyCount > 0) {
                TelegramBotPort telegram = telegramBotPortProvider.getIfAvailable();
                if (telegram != null) {
                    try {
                        ReconciliationRunJpaEntity run = runRepository.findById(runId).orElse(null);
                        LocalDate stmtDate = run != null ? run.getStatementDate() : null;
                        telegram.sendAlertToAdmins(String.format(
                                "[VNPAY RECONCILIATION] Đợt #%d (%s): phát hiện %d giao dịch lệch/thiếu (tổng=%d, khớp=%d, bỏ qua=%d).",
                                runId, stmtDate, discrepancyCount, totalRead, matchedCount, skipped));
                    } catch (Exception ex) {
                        log.warn("[VNPAY-BATCH] Failed to send Telegram alert for runId={}: {}", runId, ex.getMessage());
                    }
                }
            }
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    public JobExecutionListener reconciliationJobListener() {
        return new JobExecutionListener() {
            @Override
            public void beforeJob(JobExecution jobExecution) {
                Long runId = jobExecution.getJobParameters().getLong("runId");
                String dispatchOwner = jobExecution.getJobParameters().getString("dispatchOwner");
                if (runId != null) {
                    if (dispatchOwner == null || dispatchOwner.isBlank()) {
                        throw new IllegalStateException("MISSING_DISPATCH_OWNER: runId=" + runId);
                    }
                    int claimed = runRepository.transitionQueuedToRunningIfOwnerValid(
                            runId, dispatchOwner, LocalDateTime.now(), jobExecution.getId());
                    if (claimed == 0) {
                        throw new IllegalStateException(
                                "STALE_DISPATCH_OWNER: runId=" + runId + ", owner=" + dispatchOwner);
                    }
                }
            }

            @Override
            public void afterJob(JobExecution jobExecution) {
                if (jobExecution.getStatus() == BatchStatus.FAILED) {
                    Long runId = jobExecution.getJobParameters().getLong("runId");
                    if (runId != null) {
                        String msg = jobExecution.getAllFailureExceptions().stream()
                                .findFirst()
                                .map(Throwable::getMessage)
                                .orElse("Batch execution failed");
                        String safeMsg = msg != null && msg.length() > 500 ? msg.substring(0, 500) : msg;
                        runRepository.markFailedIfRunningByExecution(
                                runId, jobExecution.getId(), LocalDateTime.now(), safeMsg);
                    }
                }
            }
        };
    }

    private Set<String> loadCsvReferences(Path csvPath) throws Exception {
        Set<String> refs = new HashSet<>();
        try (BufferedReader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8)) {
            String line;
            boolean firstLine = true;
            while ((line = reader.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    continue;
                }
                if (line.isBlank()) {
                    continue;
                }
                int commaIdx = line.indexOf(',');
                String ref = commaIdx >= 0 ? line.substring(0, commaIdx).trim() : line.trim();
                if (!ref.isBlank()) {
                    refs.add(ref);
                }
            }
        }
        return refs;
    }
}
