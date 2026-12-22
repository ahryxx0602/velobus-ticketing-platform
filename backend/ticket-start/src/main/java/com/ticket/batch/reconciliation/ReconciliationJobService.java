package com.ticket.batch.reconciliation;

import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.ConflictException;
import com.ticket.shared.exception.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobExecutionAlreadyRunningException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
public class ReconciliationJobService {

    private static final long MAX_CSV_SIZE_BYTES = 10L * 1024L * 1024L;
    private static final long DISPATCH_LEASE_SECONDS = 30L;

    private final SpringDataReconciliationRunRepository runRepository;
    private final SpringDataReconciliationDiscrepancyRepository discrepancyRepository;
    private final JobLauncher jobLauncher;
    private final Job vnpayReconciliationJob;
    private final JobExplorer jobExplorer;

    @Value("${app.reconciliation.storage-dir:/tmp/velobus-reconciliation}")
    private String storageDir;

    public ReconciliationJobService(
            SpringDataReconciliationRunRepository runRepository,
            SpringDataReconciliationDiscrepancyRepository discrepancyRepository,
            JobLauncher jobLauncher,
            @Qualifier(VnpayReconciliationJobConfig.JOB_NAME) Job vnpayReconciliationJob) {
        this(runRepository, discrepancyRepository, jobLauncher, vnpayReconciliationJob, null);
    }

    @Autowired
    public ReconciliationJobService(
            SpringDataReconciliationRunRepository runRepository,
            SpringDataReconciliationDiscrepancyRepository discrepancyRepository,
            @Qualifier(VnpayReconciliationJobConfig.ASYNC_JOB_LAUNCHER) JobLauncher jobLauncher,
            @Qualifier(VnpayReconciliationJobConfig.JOB_NAME) Job vnpayReconciliationJob,
            JobExplorer jobExplorer) {
        this.runRepository = runRepository;
        this.discrepancyRepository = discrepancyRepository;
        this.jobLauncher = jobLauncher;
        this.vnpayReconciliationJob = vnpayReconciliationJob;
        this.jobExplorer = jobExplorer;
    }

    @AdminAuditable(action = "VNPAY_RECONCILIATION_START", resourceType = "RECONCILIATION", resourceIdSpel = "#result?.id")
    public ReconciliationRunDto submitReconciliationCsv(MultipartFile file, LocalDate statementDate, String triggeredBy) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("EMPTY_CSV_FILE", "File CSV đối soát không được để trống");
        }
        if (file.getSize() > MAX_CSV_SIZE_BYTES) {
            throw new BusinessException("CSV_FILE_TOO_LARGE", "File CSV đối soát không được vượt quá 10MB");
        }
        if (statementDate == null) {
            throw new BusinessException("INVALID_STATEMENT_DATE", "Ngày sao kê đối soát là bắt buộc");
        }

        String originalName = sanitizeFileName(file.getOriginalFilename());
        if (!originalName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new BusinessException("INVALID_FILE_EXTENSION", "Chỉ hỗ trợ định dạng tệp .csv");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("CSV_READ_ERROR", "Không thể đọc nội dung tệp CSV: " + e.getMessage());
        }

        validateUtf8TextCsv(bytes);
        String sha256 = computeSha256(bytes);

        var existingOpt = runRepository.findByFileChecksumSha256(sha256);
        if (existingOpt.isPresent()) {
            ReconciliationRunJpaEntity existing = existingOpt.get();
            if (!"FAILED".equalsIgnoreCase(existing.getStatus())) {
                throw new BusinessException("RECONCILIATION_FILE_ALREADY_PROCESSED",
                        "Tệp sao kê CSV này (SHA-256=" + sha256.substring(0, 12) + "...) đã được tiếp nhận trước đó");
            }
            restoreCsvIfMissing(existing.getStoragePath(), bytes);
            String dispatchOwner = UUID.randomUUID().toString();
            LocalDateTime leaseUntil = LocalDateTime.now().plusSeconds(DISPATCH_LEASE_SECONDS);
            int claimed = runRepository.claimFailedRunForRestart(existing.getId(), dispatchOwner, leaseUntil);
            if (claimed == 0) {
                throw new ConflictException("RECONCILIATION_RESTART_CONFLICT",
                        "Đợt đối soát #" + existing.getId() + " đã được một yêu cầu khác tiếp nhận xử lý");
            }
            ReconciliationRunJpaEntity claimedRun = runRepository.findById(existing.getId())
                    .orElseThrow(() -> new EntityNotFoundException("ReconciliationRun", existing.getId()));
            launchJobWithFencing(claimedRun, dispatchOwner);
            return toDto(claimedRun);
        }

        Path targetPath = storeCsvSafely(bytes);
        String dispatchOwner = UUID.randomUUID().toString();
        LocalDateTime leaseUntil = LocalDateTime.now().plusSeconds(DISPATCH_LEASE_SECONDS);
        ReconciliationRunJpaEntity run = runRepository.save(ReconciliationRunJpaEntity.builder()
                .statementDate(statementDate)
                .fileName(originalName)
                .fileChecksumSha256(sha256)
                .storagePath(targetPath.toAbsolutePath().toString())
                .triggeredBy(triggeredBy != null && !triggeredBy.isBlank() ? triggeredBy : "ADMIN")
                .status("QUEUED")
                .dispatchOwner(dispatchOwner)
                .dispatchLeaseUntil(leaseUntil)
                .build());

        launchJobWithFencing(run, dispatchOwner);
        return toDto(run);
    }

    public PageResponse<ReconciliationRunDto> listRuns(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<ReconciliationRunJpaEntity> result = runRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(safePage, safeSize));
        List<ReconciliationRunDto> items = result.getContent().stream().map(this::toDto).toList();
        return PageResponse.of(items, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    public ReconciliationRunDetailDto getRunDetail(Long runId, int page, int size) {
        ReconciliationRunJpaEntity run = runRepository.findById(runId)
                .orElseThrow(() -> new EntityNotFoundException("ReconciliationRun", runId));
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<ReconciliationDiscrepancyJpaEntity> pageResult =
                discrepancyRepository.findByRunIdOrderByIdAsc(runId, PageRequest.of(safePage, safeSize));

        return new ReconciliationRunDetailDto(
                toDto(run),
                PageResponse.of(pageResult.getContent(), pageResult.getNumber(), pageResult.getSize(), pageResult.getTotalElements())
        );
    }

    @AdminAuditable(action = "VNPAY_RECONCILIATION_RESTART", resourceType = "RECONCILIATION", resourceIdSpel = "#runId")
    public ReconciliationRunDto restartFailedRun(Long runId) {
        ReconciliationRunJpaEntity existing = runRepository.findById(runId)
                .orElseThrow(() -> new EntityNotFoundException("ReconciliationRun", runId));
        if (!"FAILED".equalsIgnoreCase(existing.getStatus())) {
            throw new ConflictException("RECONCILIATION_RESTART_CONFLICT",
                    "Đợt đối soát #" + runId + " đang ở trạng thái " + existing.getStatus() + ", không thể khởi chạy lại");
        }
        Path csvPath = Path.of(existing.getStoragePath());
        if (!Files.exists(csvPath)) {
            throw new BusinessException("RECONCILIATION_FILE_MISSING",
                    "Không tìm thấy tệp CSV lưu trữ để khởi chạy lại từ checkpoint");
        }

        String dispatchOwner = UUID.randomUUID().toString();
        LocalDateTime leaseUntil = LocalDateTime.now().plusSeconds(DISPATCH_LEASE_SECONDS);
        int claimed = runRepository.claimFailedRunForRestart(runId, dispatchOwner, leaseUntil);
        if (claimed == 0) {
            throw new ConflictException("RECONCILIATION_RESTART_CONFLICT",
                    "Đợt đối soát #" + runId + " đã được một yêu cầu khác tiếp nhận xử lý");
        }

        ReconciliationRunJpaEntity claimedRun = runRepository.findById(runId)
                .orElseThrow(() -> new EntityNotFoundException("ReconciliationRun", runId));
        launchJobWithFencing(claimedRun, dispatchOwner);
        return toDto(claimedRun);
    }

    public boolean recoverStaleQueuedRun(Long runId) {
        ReconciliationRunJpaEntity run = runRepository.findById(runId).orElse(null);
        if (run == null || !"QUEUED".equalsIgnoreCase(run.getStatus())) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        if (run.getDispatchOwner() == null || run.getDispatchLeaseUntil() == null
                || !run.getDispatchLeaseUntil().isBefore(now)) {
            return false;
        }
        if (jobExplorer != null) {
            Set<JobExecution> running = jobExplorer.findRunningJobExecutions(VnpayReconciliationJobConfig.JOB_NAME);
            boolean hasRunningForRunId = running.stream()
                    .anyMatch(exec -> runId.equals(exec.getJobParameters().getLong("runId")));
            if (hasRunningForRunId) {
                return false;
            }
        }
        int recovered = runRepository.recoverExpiredQueuedRun(
                runId, run.getDispatchOwner(), now, "Dispatch lease expired before execution");
        return recovered == 1;
    }

    protected void launchJobWithFencing(ReconciliationRunJpaEntity run, String dispatchOwner) {
        JobParameters params = new JobParametersBuilder()
                .addLong("runId", run.getId(), true)
                .addString("statementDate", run.getStatementDate().toString(), true)
                .addString("csvPath", run.getStoragePath(), true)
                .addString("fileChecksumSha256", run.getFileChecksumSha256(), true)
                .addString("dispatchOwner", dispatchOwner, false)
                .toJobParameters();

        try {
            jobLauncher.run(vnpayReconciliationJob, params);
        } catch (JobExecutionAlreadyRunningException ex) {
            log.warn("[VNPAY-BATCH] JobExecution already running for runId={}: {}", run.getId(), ex.getMessage());
            throw new ConflictException("RECONCILIATION_ALREADY_RUNNING",
                    "Đợt đối soát #" + run.getId() + " đang có một JobExecution hoạt động");
        } catch (Exception ex) {
            log.error("[VNPAY-BATCH] Job launch failed for runId={}: {}", run.getId(), ex.getMessage(), ex);
            String msg = ex.getMessage();
            String safeMsg = msg != null && msg.length() > 500 ? msg.substring(0, 500) : msg;
            runRepository.markFailedIfQueuedByOwner(run.getId(), dispatchOwner, safeMsg);
            throw new BusinessException("RECONCILIATION_LAUNCH_FAILED",
                    "Không thể khởi chạy đợt đối soát #" + run.getId() + ": " + safeMsg);
        }
    }

    private void restoreCsvIfMissing(String storagePath, byte[] bytes) {
        try {
            Path dir = Path.of(storageDir).toAbsolutePath().normalize();
            Path target = Path.of(storagePath).toAbsolutePath().normalize();
            if (!target.startsWith(dir)) {
                throw new BusinessException("INVALID_STORAGE_PATH", "Đường dẫn lưu trữ không hợp lệ");
            }
            if (!Files.exists(target)) {
                Files.createDirectories(dir);
                Files.write(target, bytes);
            }
        } catch (IOException ex) {
            throw new BusinessException("CSV_STORAGE_ERROR", "Không thể khôi phục tệp CSV đối soát: " + ex.getMessage());
        }
    }

    private Path storeCsvSafely(byte[] bytes) {
        try {
            Path dir = Path.of(storageDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Path target = dir.resolve(UUID.randomUUID() + ".csv").normalize();
            if (!target.startsWith(dir)) {
                throw new BusinessException("INVALID_STORAGE_PATH", "Đường dẫn lưu trữ không hợp lệ");
            }
            Files.write(target, bytes);
            return target;
        } catch (IOException ex) {
            throw new BusinessException("CSV_STORAGE_ERROR", "Không thể lưu tệp CSV đối soát: " + ex.getMessage());
        }
    }

    private void validateUtf8TextCsv(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                throw new BusinessException("INVALID_CSV_CONTENT", "Tệp CSV chứa ký tự nhị phân không hợp lệ");
            }
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
        } catch (CharacterCodingException ex) {
            throw new BusinessException("INVALID_CSV_ENCODING", "Tệp CSV phải được mã hóa UTF-8 hợp lệ");
        }
    }

    private String sanitizeFileName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "statement.csv";
        }
        String base = Path.of(raw).getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_");
        return base.length() > 255 ? base.substring(0, 255) : base;
    }

    private String computeSha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private ReconciliationRunDto toDto(ReconciliationRunJpaEntity e) {
        int missingInStatement = e.getId() != null
                ? discrepancyRepository.countByRunIdAndDiscrepancyType(e.getId(), "MISSING_AT_VNPAY")
                : 0;
        int missingInSystem = e.getId() != null
                ? discrepancyRepository.countByRunIdAndDiscrepancyType(e.getId(), "MISSING_IN_SYSTEM")
                : 0;
        return new ReconciliationRunDto(
                e.getId(),
                e.getStatementDate(),
                e.getFileName(),
                e.getFileChecksumSha256(),
                e.getTriggeredBy(),
                e.getBatchJobExecutionId(),
                e.getStatus(),
                e.getTotalRows(),
                e.getMatchedCount(),
                e.getDiscrepancyCount(),
                e.getSkippedCount(),
                e.getErrorMessage(),
                e.getStartedAt(),
                e.getCompletedAt(),
                e.getCreatedAt(),
                missingInStatement,
                missingInSystem
        );
    }

    public record ReconciliationRunDto(
            Long id,
            LocalDate statementDate,
            String fileName,
            String fileChecksumSha256,
            String triggeredBy,
            Long batchJobExecutionId,
            String status,
            int totalRows,
            int matchedCount,
            int discrepancyCount,
            int skippedCount,
            String errorMessage,
            java.time.LocalDateTime startedAt,
            java.time.LocalDateTime completedAt,
            java.time.LocalDateTime createdAt,
            int missingInStatementCount,
            int missingInSystemCount
    ) {
        public ReconciliationRunDto(
                Long id,
                LocalDate statementDate,
                String fileName,
                String fileChecksumSha256,
                String triggeredBy,
                Long batchJobExecutionId,
                String status,
                int totalRows,
                int matchedCount,
                int discrepancyCount,
                int skippedCount,
                String errorMessage,
                java.time.LocalDateTime startedAt,
                java.time.LocalDateTime completedAt,
                java.time.LocalDateTime createdAt
        ) {
            this(id, statementDate, fileName, fileChecksumSha256, triggeredBy, batchJobExecutionId, status,
                    totalRows, matchedCount, discrepancyCount, skippedCount, errorMessage,
                    startedAt, completedAt, createdAt, 0, 0);
        }
    }

    public record ReconciliationRunDetailDto(
            ReconciliationRunDto run,
            PageResponse<ReconciliationDiscrepancyJpaEntity> discrepancies
    ) {}
}
