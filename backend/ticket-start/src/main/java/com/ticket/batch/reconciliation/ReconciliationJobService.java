package com.ticket.batch.reconciliation;

import com.ticket.shared.annotation.AdminAuditable;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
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
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReconciliationJobService {

    private static final long MAX_CSV_SIZE_BYTES = 10L * 1024L * 1024L;

    private final SpringDataReconciliationRunRepository runRepository;
    private final SpringDataReconciliationDiscrepancyRepository discrepancyRepository;
    private final JobLauncher jobLauncher;
    @Qualifier(VnpayReconciliationJobConfig.JOB_NAME)
    private final Job vnpayReconciliationJob;

    @Value("${app.reconciliation.storage-dir:/tmp/velobus-reconciliation}")
    private String storageDir;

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

        if (runRepository.findByFileChecksumSha256(sha256).isPresent()) {
            throw new BusinessException("RECONCILIATION_FILE_ALREADY_PROCESSED",
                    "Tệp sao kê CSV này (SHA-256=" + sha256.substring(0, 12) + "...) đã được tiếp nhận trước đó");
        }

        Path targetPath = storeCsvSafely(bytes);
        ReconciliationRunJpaEntity run = runRepository.save(ReconciliationRunJpaEntity.builder()
                .statementDate(statementDate)
                .fileName(originalName)
                .fileChecksumSha256(sha256)
                .storagePath(targetPath.toAbsolutePath().toString())
                .triggeredBy(triggeredBy != null && !triggeredBy.isBlank() ? triggeredBy : "ADMIN")
                .status("QUEUED")
                .build());

        launchJobAsync(run);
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
        ReconciliationRunJpaEntity run = runRepository.findById(runId)
                .orElseThrow(() -> new EntityNotFoundException("ReconciliationRun", runId));
        if (!"FAILED".equalsIgnoreCase(run.getStatus())) {
            throw new BusinessException("INVALID_RECONCILIATION_STATUS",
                    "Chỉ có thể khởi chạy lại đợt đối soát đang ở trạng thái FAILED");
        }
        Path csvPath = Path.of(run.getStoragePath());
        if (!Files.exists(csvPath)) {
            throw new BusinessException("RECONCILIATION_FILE_MISSING",
                    "Không tìm thấy tệp CSV lưu trữ để khởi chạy lại từ checkpoint");
        }

        run.setStatus("QUEUED");
        run.setErrorMessage(null);
        runRepository.save(run);

        launchJobAsync(run);
        return toDto(run);
    }

    protected void launchJobAsync(ReconciliationRunJpaEntity run) {
        JobParameters params = new JobParametersBuilder()
                .addLong("runId", run.getId())
                .addString("statementDate", run.getStatementDate().toString())
                .addString("csvPath", run.getStoragePath())
                .addString("fileChecksumSha256", run.getFileChecksumSha256())
                .toJobParameters();

        Thread.ofVirtual().name("vnpay-reconcile-" + run.getId()).start(() -> {
            try {
                jobLauncher.run(vnpayReconciliationJob, params);
            } catch (Exception ex) {
                log.error("[VNPAY-BATCH] Async job launch failed for runId={}: {}", run.getId(), ex.getMessage(), ex);
                runRepository.findById(run.getId()).ifPresent(r -> {
                    r.setStatus("FAILED");
                    String msg = ex.getMessage();
                    r.setErrorMessage(msg != null && msg.length() > 500 ? msg.substring(0, 500) : msg);
                    runRepository.save(r);
                });
            }
        });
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
                e.getCreatedAt()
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
            java.time.LocalDateTime createdAt
    ) {}

    public record ReconciliationRunDetailDto(
            ReconciliationRunDto run,
            PageResponse<ReconciliationDiscrepancyJpaEntity> discrepancies
    ) {}
}
