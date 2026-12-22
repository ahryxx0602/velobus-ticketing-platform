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
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.item.Chunk;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class VnpayReconciliationJobConfig {

    public static final String JOB_NAME = "vnpayReconciliationJob";
    private static final int CHUNK_SIZE = 100;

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
                .listener(new SkipListener<VnpayStatementRow, ReconciliationOutcome>() {
                    @Override
                    public void onSkipInRead(Throwable t) {
                        log.warn("[VNPAY-BATCH] Skipped malformed CSV row: {}", t.getMessage());
                    }
                })
                .build();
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
                    return ReconciliationOutcome.builder()
                            .discrepancyType("MISSING_IN_SYSTEM")
                            .paymentReference(ref)
                            .vnpayTransactionNo(txnNo)
                            .vnpayResponseCode(respCode)
                            .vnpayAmount(vnpayAmountVnd)
                            .build();
                }
                return ReconciliationOutcome.builder()
                        .discrepancyType("MATCHED")
                        .paymentReference(ref)
                        .vnpayTransactionNo(txnNo)
                        .vnpayResponseCode(respCode)
                        .vnpayAmount(vnpayAmountVnd)
                        .build();
            }

            PaymentJpaEntity payment = paymentOpt.get();
            BigDecimal systemAmount = payment.getAmount() != null
                    ? payment.getAmount().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

            if ("00".equals(respCode)
                    && (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.FAILED)) {
                return ReconciliationOutcome.builder()
                        .discrepancyType("STATUS_MISMATCH_PAID_AT_VNPAY")
                        .paymentId(payment.getId())
                        .paymentReference(ref)
                        .vnpayTransactionNo(txnNo)
                        .systemStatus(payment.getStatus().name())
                        .vnpayResponseCode(respCode)
                        .systemAmount(systemAmount)
                        .vnpayAmount(vnpayAmountVnd)
                        .build();
            }

            if ("00".equals(respCode) && systemAmount.compareTo(vnpayAmountVnd) != 0) {
                return ReconciliationOutcome.builder()
                        .discrepancyType("AMOUNT_MISMATCH")
                        .paymentId(payment.getId())
                        .paymentReference(ref)
                        .vnpayTransactionNo(txnNo)
                        .systemStatus(payment.getStatus().name())
                        .vnpayResponseCode(respCode)
                        .systemAmount(systemAmount)
                        .vnpayAmount(vnpayAmountVnd)
                        .build();
            }

            return ReconciliationOutcome.builder()
                    .discrepancyType("MATCHED")
                    .paymentId(payment.getId())
                    .paymentReference(ref)
                    .vnpayTransactionNo(txnNo)
                    .systemStatus(payment.getStatus().name())
                    .vnpayResponseCode(respCode)
                    .systemAmount(systemAmount)
                    .vnpayAmount(vnpayAmountVnd)
                    .build();
        };
    }

    @Bean
    @StepScope
    public ItemWriter<ReconciliationOutcome> discrepancyItemWriter(
            @Value("#{jobParameters['runId']}") Long runId) {
        return (Chunk<? extends ReconciliationOutcome> chunk) -> {
            List<ReconciliationDiscrepancyJpaEntity> toSave = new ArrayList<>();
            Set<Long> paymentIdsToFlag = new LinkedHashSet<>();

            for (ReconciliationOutcome outcome : chunk.getItems()) {
                if (outcome == null || outcome.isMatched()) {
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
            LocalDateTime from = statementDate.atStartOfDay();
            LocalDateTime to = statementDate.plusDays(1).atStartOfDay();

            int pageIdx = 0;
            Page<PaymentJpaEntity> page;
            do {
                page = paymentRepository.findByPaymentMethodAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        PaymentMethod.VNPAY, PaymentStatus.SUCCESS, from, to, PageRequest.of(pageIdx, CHUNK_SIZE));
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
            for (StepExecution stepExec : jobExec.getStepExecutions()) {
                if ("reconcileCsvStep".equals(stepExec.getStepName())) {
                    totalRead = Math.toIntExact(stepExec.getReadCount());
                    skipped = Math.toIntExact(stepExec.getSkipCount());
                }
            }
            int discrepancyCount = discrepancyRepository.countByRunId(runId);
            int matchedCount = Math.max(0, totalRead - discrepancyCount);

            ReconciliationRunJpaEntity run = runRepository.findById(runId)
                    .orElseThrow(() -> new IllegalStateException("ReconciliationRun not found: " + runId));
            run.setTotalRows(totalRead);
            run.setSkippedCount(skipped);
            run.setDiscrepancyCount(discrepancyCount);
            run.setMatchedCount(matchedCount);
            run.setStatus("COMPLETED");
            run.setCompletedAt(LocalDateTime.now());
            run.setErrorMessage(null);
            runRepository.save(run);

            if (discrepancyCount > 0) {
                TelegramBotPort telegram = telegramBotPortProvider.getIfAvailable();
                if (telegram != null) {
                    try {
                        telegram.sendAlertToAdmins(String.format(
                                "[VNPAY RECONCILIATION] Đợt #%d (%s): phát hiện %d giao dịch lệch/thiếu (tổng=%d, khớp=%d, bỏ qua=%d).",
                                run.getId(), run.getStatementDate(), discrepancyCount, totalRead, matchedCount, skipped));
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
                if (runId != null) {
                    runRepository.findById(runId).ifPresent(run -> {
                        run.setStatus("RUNNING");
                        run.setBatchJobExecutionId(jobExecution.getId());
                        if (run.getStartedAt() == null) {
                            run.setStartedAt(LocalDateTime.now());
                        }
                        runRepository.save(run);
                    });
                }
            }

            @Override
            public void afterJob(JobExecution jobExecution) {
                if (jobExecution.getStatus() == BatchStatus.FAILED) {
                    Long runId = jobExecution.getJobParameters().getLong("runId");
                    if (runId != null) {
                        runRepository.findById(runId).ifPresent(run -> {
                            run.setStatus("FAILED");
                            run.setCompletedAt(LocalDateTime.now());
                            String msg = jobExecution.getAllFailureExceptions().stream()
                                    .findFirst()
                                    .map(Throwable::getMessage)
                                    .orElse("Batch execution failed");
                            run.setErrorMessage(msg != null && msg.length() > 500 ? msg.substring(0, 500) : msg);
                            runRepository.save(run);
                        });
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
