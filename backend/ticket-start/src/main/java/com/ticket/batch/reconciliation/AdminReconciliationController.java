package com.ticket.batch.reconciliation;

import com.ticket.shared.dto.ApiResponse;
import com.ticket.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.security.Principal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/admin/payments/reconciliation-jobs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminReconciliationController {

    private final ReconciliationJobService reconciliationJobService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ReconciliationJobService.ReconciliationRunDto>> startReconciliationJob(
            @RequestPart("file") MultipartFile file,
            @RequestParam("statementDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate statementDate,
            Principal principal) {
        String triggeredBy = principal != null && principal.getName() != null ? principal.getName() : "ADMIN";
        ReconciliationJobService.ReconciliationRunDto run =
                reconciliationJobService.submitReconciliationCsv(file, statementDate, triggeredBy);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.ok("VNPay reconciliation job queued successfully", run));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ReconciliationJobService.ReconciliationRunDto>>> listRuns(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Reconciliation runs retrieved successfully",
                reconciliationJobService.listRuns(page, size)));
    }

    @GetMapping("/{runId}")
    public ResponseEntity<ApiResponse<ReconciliationJobService.ReconciliationRunDetailDto>> getRunDetail(
            @PathVariable Long runId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Reconciliation run detail retrieved successfully",
                reconciliationJobService.getRunDetail(runId, page, size)));
    }

    @PostMapping("/{runId}/restart")
    public ResponseEntity<ApiResponse<ReconciliationJobService.ReconciliationRunDto>> restartFailedRun(
            @PathVariable Long runId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.ok(
                        "VNPay reconciliation job restart queued successfully",
                        reconciliationJobService.restartFailedRun(runId)));
    }
}
