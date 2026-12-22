# Tài Liệu Thiết Kế Kỹ Thuật: Spring AOP, JDBC Batching & Spring Batch (VNPay Reconciliation)

- **Dự án:** VeloBus Ticketing & Escrow Marketplace Platform
- **Trạng thái:** `DRAFT — CHỜ PHÊ DUYỆT (APPROVAL GATE)`
- **Phạm vi:** Backend Modular Monolith (`Java 21`, `Spring Boot 3.5.16`, `MySQL 8.4`, `Redis 7.2`)
- **Tài liệu liên quan:**
  - [01.clean-hexagonal-architecture.md](../05-architecture-fsm/01.clean-hexagonal-architecture.md)
  - [03.concurrency-workflows.md](../05-architecture-fsm/03.concurrency-workflows.md)
  - [01.schema-and-erd.md](../03-database-design/01.schema-and-erd.md)
  - [RUNBOOK.md](../RUNBOOK.md)

---

## 1. Bối Cảnh & Mục Tiêu Thiết Kế

### 1.1. Hiện trạng kỹ thuật đã khảo sát trên codebase
Qua rà soát trực tiếp mã nguồn tại nhánh `main` (commit `fe46323`), hệ thống hiện có các đặc điểm cần nâng cấp ở tầng hạ tầng vận hành và xử lý dữ liệu hàng loạt:

| Hạng mục | Hiện trạng thực tế trong mã nguồn | Rủi ro / Hạn chế khi mở rộng |
|---|---|---|
| **Scheduler đa replica** | 3 job chạy định kỳ: `BookingExpirationScheduler` (30s), `EscrowSettlementScheduler` (60s), `NotificationRetryScheduler` (60s) chưa có distributed lock. | Khi scale `>= 2` backend instances, nhiều instance chạy trùng 1 chu kỳ, gây lock contention trên `operator_wallets` và `bookings`. |
| **Chunking trên Scheduler** | `BookingCommandServiceImpl` giới hạn 100/lần (không drain loop); `NotificationCommandServiceImpl` giới hạn 20/lần (chưa `SKIP LOCKED`); `SpringDataTripRepository.findUnsettledTripsBefore()` **không có `LIMIT`/phân trang**. | Nếu hệ thống gián đoạn dài ngày, `EscrowSettlementScheduler` tải toàn bộ chuyến tồn đọng vào heap RAM trong 1 `List`. |
| **JDBC Insert Batching** | `application-prod.yml` cấu hình `hibernate.jdbc.batch_size: 50`, nhưng `SeatJpaEntity` dùng `GenerationType.IDENTITY` và JDBC URL chưa có `rewriteBatchedStatements=true`. | Hibernate tự tắt insert batching với `IDENTITY`. `TripRepositoryImpl.save()` gọi `saveAll(seatEntities)` vẫn bắn 40–45 câu `INSERT` riêng lẻ mỗi chuyến xe. |
| **Admin Audit Trail** | Các hành động tài chính/quản trị (`approveWithdrawal`, `rejectWithdrawal`, `forceRefund`, đổi hoa hồng, khóa user/role) chỉ ghi `log.info(...)` vào file log ứng dụng. | Khó truy vấn lịch sử thao tác quản trị theo đối tượng/thời gian và không có bằng chứng kiểm toán lưu trữ bền vững trong DB. |
| **Đối soát VNPay cuối ngày** | Hệ thống đã xử lý tốt IPN thời gian thực và cờ `payments.reconciliation_required`, nhưng chưa có cơ chế đối soát hàng loạt với file sao kê (CSV) cuối ngày từ VNPay. | Trường hợp ngân hàng đã trừ tiền nhưng IPN thất lạc hoàn toàn (không tới server) không được tự động phát hiện cuối ngày. |

### 1.2. Mục tiêu (Goals)
1. **Spring AOP:** Chuẩn hóa 4 cross-cutting concerns (`@DistributedScheduledLock`, `@AdminAuditable`, `@RetryOnOptimisticLock`, `@MonitorPerformance`) mà không làm bẩn tầng `*-domain`.
2. **JDBC Batching & Chunked Schedulers:** Triệt tiêu "batching giả" khi tạo ghế chuyến xe; chuẩn hóa chunking + `SKIP LOCKED` cho 3 scheduler hiện có.
3. **Spring Batch:** Thiết kế job đối soát VNPay cuối ngày (`vnpayReconciliationJob`) đạt chuẩn restartable, có `SkipPolicy`, checkpoint theo chunk, và bảo toàn tuyệt đối các bất biến tài chính hiện tại.

### 1.3. Ngoài phạm vi (Non-Goals)
- **Không** dùng Spring Batch thay thế 3 `@Scheduled` job tần suất cao (30s–60s) vì chi phí ghi bảng metadata `BATCH_*` sẽ gây phình CSDL không cần thiết.
- **Không** thay đổi hợp đồng API hiện hành của Customer Portal, Operator Portal, hoặc phá vỡ ma trận RBAC chuẩn **7 Modules × 26 Permissions** (`AdminPermissionCatalog`).
- **Không** dùng AOP để giấu logic bảo mật cốt lõi (`AdminApiPermissionFilter`, `@PreAuthorize`, `findByIdAndOperatorId`).
- **Không** tự động ghi đè số dư ví Escrow hoặc tự động xác nhận booking đã `EXPIRED` trong job đối soát CSV; job chỉ tạo bằng chứng đối soát và gắn cờ `reconciliation_required = true` để Admin thẩm định.

---

## 2. Kiến Trúc Tổng Thể & Tuân Thủ DDD / Hexagonal

```mermaid
flowchart TB
    subgraph SK["shared-kernel (0% Spring Dependencies)"]
        ANN["Annotations: @AdminAuditable, @DistributedScheduledLock, @RetryOnOptimisticLock, @MonitorPerformance"]
    end

    subgraph BC["6 Bounded Contexts (Domain / Application / Infrastructure / Presentation)"]
        APP["Application Services & Schedulers (Gắn Annotation thuần)"]
        REPO["TripRepositoryImpl (JdbcTemplate.batchUpdate ghế)"]
        SCHED["3 Schedulers (Chunking + SKIP LOCKED)"]
    end

    subgraph TS["ticket-start (Spring Boot Composition Root)"]
        AOP["AOP Aspects Layer (@Order chuẩn hóa)"]
        AUDIT["AdminAuditLog Repository & Table (V5)"]
        BATCH["Spring Batch: vnpayReconciliationJob (V6)"]
        PROM["Micrometer / Prometheus Metrics"]
    end

    subgraph INFRA["Infrastructure Services"]
        MYSQL["MySQL 8.4 (InnoDB + rewriteBatchedStatements=true)"]
        REDIS["Redis 7.2 (Owner-Token Lease Lock)"]
    end

    ANN -.-> APP
    APP --> AOP
    AOP --> REDIS
    AOP --> AUDIT
    AOP --> PROM
    AUDIT --> MYSQL
    REPO --> MYSQL
    SCHED --> MYSQL
    BATCH --> MYSQL
```

### Quy tắc phụ thuộc module (Dependency Direction)
- `shared-kernel` hiện chỉ phụ thuộc `jakarta.validation-api` và `jackson-databind`. Do đó mọi custom annotation (`com.ticket.shared.annotation.*`) phải là **pure Java annotations**, tuyệt đối không import `org.aspectj.*` hay `org.springframework.*`.
- Toàn bộ `@Aspect`, `AdminAuditLogJpaEntity`, và Spring Batch configuration được đặt trong `ticket-start` (hoặc sub-package chuyên biệt `com.ticket.aop.*` và `com.ticket.batch.reconciliation.*` thuộc `ticket-start`) để truy cập xuyên context mà không tạo vòng lặp dependency giữa 6 Bounded Contexts.

---

## 3. Trụ Cột 1: Kiến Trúc Spring AOP

### 3.1. Thứ tự thực thi Advice (`@Order`) — Bắt buộc tuân thủ

Để tránh lỗi nhả lock trước khi DB commit hoặc retry bên trong cùng 1 transaction đã rollback-only, thứ tự bọc Proxy phải được cố định nghiêm ngặt:

```mermaid
flowchart LR
    REQ["Caller / Scheduler"] --> L1["1. @MonitorPerformance\n(Order: HIGHEST + 10)"]
    L1 --> L2["2. @DistributedScheduledLock\n(Order: HIGHEST + 20)"]
    L2 --> L3["3. @RetryOnOptimisticLock\n(Order: HIGHEST + 30)"]
    L3 --> L4["4. @Transactional\n(Order: LOWEST_PRECEDENCE)"]
    L4 --> L5["5. @AdminAuditable\n(Order: HIGHEST + 40 — ghi log REQUIRES_NEW\nhoặc sau khi commit)"]
    L5 --> TARGET["Target Method"]
```

> **Cảnh báo kỹ thuật về `this.method()` (Self-Invocation):** Spring AOP dựa trên proxy. Các method gắn annotation AOP phải được gọi qua Spring Bean từ bên ngoài (không tự gọi nội bộ `this.xxx()`). Đối với `EscrowSettlementScheduler`, tiếp tục giữ `TransactionTemplate` cho từng chuyến xe bên trong vòng lặp, còn `@DistributedScheduledLock` đặt ở method ngoài cùng `processEscrowSettlements()`.

---

### 3.2. `@DistributedScheduledLock` — Khóa phân tán cho Scheduler đa instance

- **Annotation (`shared-kernel`):**
  ```java
  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  public @interface DistributedScheduledLock {
      String key();
      long leaseSeconds() default 55;
      long minHoldSeconds() default 0; // Tránh instance khác chạy ngay khi job kết thúc quá nhanh (< 1s)
  }
  ```
- **Cơ chế khóa (`DistributedScheduledLockAspect` trong `ticket-start`):**
  - Tái sử dụng đúng mẫu **Owner-Token Lease Lock** (`SETNX` + `TTL` + Lua CAS delete) đã được kiểm chứng ở `RedisSeatLockRepository` (không tạo thêm phụ thuộc bên thứ ba nếu không cần, dùng trực tiếp `RedissonClient` hiện có).
  - Lock key chuẩn hóa: `lock:scheduler:{key}` với value là `instanceId:UUID`.
  - Nếu không lấy được lock (instance khác đang giữ): ghi `log.debug(...)` và **skip an toàn** chu kỳ đó (không throw exception).
  - Nếu job kết thúc sớm hơn `minHoldSeconds`: giữ nguyên TTL tối thiểu (không xóa ngay) để tránh hiện tượng clock-skew giữa các node khiến 2 node cùng chạy trong cùng cửa sổ vài trăm mili-giây; ngược lại giải phóng bằng Lua CAS delete trong `finally`.
  - **Fail-safe khi Redis sự cố:** Nếu Redis mất kết nối, ghi `log.error` + tăng metric `velobus.scheduler.lock.error` và **không** thực thi job (fail-closed) để ngăn double-settlement trên đa replica. (Cấu hình flag `app.scheduler.lock.enabled=true`, mặc định tắt trong profile unit test không có Redis).
- **Áp dụng cho 3 Scheduler:**
  1. `BookingExpirationScheduler.scanAndExpireBookings()` → `key = "booking-expiration"`, `leaseSeconds = 25`, `minHoldSeconds = 5`.
  2. `EscrowSettlementScheduler.processEscrowSettlements()` → `key = "escrow-settlement"`, `leaseSeconds = 55`, `minHoldSeconds = 10`.
  3. `NotificationRetryScheduler.retryFailedNotifications()` → `key = "notification-retry"`, `leaseSeconds = 55`, `minHoldSeconds = 10`.

---

### 3.3. `@AdminAuditable` & Bảng `admin_audit_logs` (Migration `V5`)

- **Annotation (`shared-kernel`):**
  ```java
  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  public @interface AdminAuditable {
      String action();          // VD: "WITHDRAWAL_APPROVE", "BOOKING_FORCE_REFUND"
      String resourceType();    // VD: "WITHDRAWAL", "BOOKING", "OPERATOR", "USER", "ROLE", "SETTINGS"
      String resourceIdSpel() default ""; // VD: "#withdrawalId" hoặc "#result?.id"
      boolean includeSummary() default true;
  }
  ```
- **Schema bảng `admin_audit_logs` (Migration `V5` + `environment/init.sql`):**
  ```sql
  CREATE TABLE IF NOT EXISTS admin_audit_logs (
      id BIGINT AUTO_INCREMENT PRIMARY KEY,
      actor_username VARCHAR(100) NOT NULL,
      actor_user_id BIGINT NULL,
      actor_roles VARCHAR(255) NOT NULL,
      action VARCHAR(80) NOT NULL,
      resource_type VARCHAR(50) NOT NULL,
      resource_id VARCHAR(100) NULL,
      outcome VARCHAR(20) NOT NULL,          -- SUCCESS | FAILED
      error_code VARCHAR(80) NULL,
      client_ip VARCHAR(64) NULL,
      request_uri VARCHAR(255) NULL,
      http_method VARCHAR(10) NULL,
      summary_json TEXT NULL,                -- Đã redact mọi trường nhạy cảm (password, token, accountNumber...)
      duration_ms BIGINT NOT NULL,
      created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
      INDEX idx_audit_created (created_at DESC),
      INDEX idx_audit_actor (actor_username, created_at DESC),
      INDEX idx_audit_resource (resource_type, resource_id, created_at DESC),
      INDEX idx_audit_action (action, created_at DESC)
  );
  ```
- **Chính sách bảo mật & toàn vẹn dữ liệu Audit:**
  - **Transaction boundary (`Propagation.REQUIRES_NEW`):** Ghi `admin_audit_logs` trong transaction tách biệt để **lưu được cả các lần thao tác bị từ chối/thất bại** (`outcome = FAILED`, `error_code = ...`), kể cả khi transaction nghiệp vụ chính bị rollback.
  - **Không làm hỏng nghiệp vụ nếu bảng audit gặp lỗi bất ngờ:** Trong `AdminAuditAspect`, lỗi ghi audit phải được bắt, log mức `ERROR` kèm metric cảnh báo `velobus.audit.write.failure`, nhưng không được làm rollback một lệnh tài chính đã commit.
  - **Redaction / Masking bắt buộc (Zero Secret/PII Leakage):** Tuyệt đối không serialize nguyên raw request/arguments chứa `password`, `newPassword`, `token`, `secret`, `accountNumber` (nếu ghi `summary_json`, chỉ whitelisting các trường an toàn như `amount`, `commissionRate`, `status`, `reason`/`note` đã cắt độ dài tối đa 500 ký tự).
- **Danh sách điểm gắn `@AdminAuditable` giai đoạn đầu (12 thao tác trọng yếu):**
  1. `PartnerAdminServiceImpl`: `approveWithdrawal`, `rejectWithdrawal`, `approveOperator`, `rejectOperator`, `suspendOperator`, `updateOperatorCommission`, `updateGlobalCommissionRate`.
  2. `AdminBookingService` / `BookingCommandServiceImpl`: `forceRefundBooking`.
  3. `AdminPaymentService` / `AdminReconcilePaymentUseCase`: `resolveReconciliation`.
  4. `AdminUserService` / `AdminRoleService`: `updateUserStatus`, `resetUserPassword`, `assignUserRole`, `createRole`, `updateRole`, `deleteRole`.
  5. `SystemSettingService`: `updateSettings`.

---

### 3.4. `@RetryOnOptimisticLock`

- **Annotation (`shared-kernel`):**
  ```java
  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  public @interface RetryOnOptimisticLock {
      int maxAttempts() default 3;
      long initialBackoffMs() default 30;
      long maxBackoffMs() default 200;
  }
  ```
- **Cơ chế (`OptimisticLockRetryAspect`):**
  - Chỉ retry khi bắt được `OptimisticLockingFailureException` hoặc `jakarta.persistence.OptimisticLockException`.
  - **Tuyệt đối không retry** với `BusinessException`, `DataIntegrityViolationException`, hoặc các hàm không idempotent.
  - Chạy **bên ngoài** `@Transactional` (`@Order(Ordered.HIGHEST_PRECEDENCE + 30)`) và kiểm tra `TransactionSynchronizationManager.isActualTransactionActive()` — nếu đang nằm trong transaction cha thì fail-fast không retry (tránh retry vô ích trên Hibernate PersistenceContext bẩn).
  - Áp dụng có chọn lọc cho các thao tác cập nhật ví có `@Version` (như `settleTrip`, credit/refund listener) nơi xung đột optimistic lock là transient contention hợp lệ.

---

### 3.5. `@MonitorPerformance` (Micrometer + Prometheus)

- **Annotation (`shared-kernel`):**
  ```java
  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  public @interface MonitorPerformance {
      String metricName();
      long slowThresholdMs() default 500;
  }
  ```
- **Cơ chế (`PerformanceMonitorAspect`):**
  - Ghi nhận `Timer` trên `MeterRegistry` (tự động expose qua `/internal/actuator/prometheus` đã mở sẵn tại `application-prod.yml`) với tag `operation`, `outcome` (`success`/`error`).
  - Nếu `elapsedMs >= slowThresholdMs`, phát `log.warn("[SLOW-OP] operation={} elapsedMs={} outcome={}", ...)`.
  - Áp dụng cho các hot-path: `BookingCommandServiceImpl.holdSeats`, `PaymentServiceImpl.handleCallback`, `PartnerCommandServiceImpl.requestWithdrawal`, `EscrowSettlementScheduler.settleTrip`, và `vnpayReconciliationJob`.

---

## 4. Trụ Cột 2: JDBC Batching & Chunked Schedulers

### 4.1. Triệt tiêu "Batching Giả" khi tạo ghế chuyến xe

- **Nguyên nhân gốc trong codebase:**
  - `SeatJpaEntity` sử dụng `@GeneratedValue(strategy = GenerationType.IDENTITY)` (`seats.id BIGINT AUTO_INCREMENT`).
  - Với chiến lược `IDENTITY`, Hibernate tắt JDBC insert batching dù `hibernate.jdbc.batch_size: 50` đã được bật trong `application-prod.yml`.
  - Ngoài ra, JDBC URL trong `application-prod.yml` và `application.yml` chưa có tham số `rewriteBatchedStatements=true` của MySQL Connector/J.
- **Giải pháp thiết kế (không đổi kiểu khóa chính `BIGINT AUTO_INCREMENT`):**
  1. Bổ sung `&rewriteBatchedStatements=true` vào JDBC URL (`application.yml`, `application-prod.yml`, `application-test.yml`).
  2. Trong `TripRepositoryImpl.save(Trip trip)` (tại `catalog-infrastructure`), thay `springDataSeatRepository.saveAll(seatEntities)` bằng `JdbcTemplate.batchUpdate(...)` (chunk 50 ghế/batch):
     ```sql
     INSERT INTO seats (trip_id, seat_number, seat_type, price_multiplier, created_at)
     VALUES (?, ?, ?, ?, ?)
     ```
  3. **Hiệu quả kỳ vọng:** Giảm từ **40–45 round-trip SQL** xuống **1 round-trip multi-row INSERT** cho mỗi chuyến xe mới; bảo toàn nguyên vẹn ràng buộc `uq_trip_seat (trip_id, seat_number)` và tương thích 100% với `ddl-auto: validate` và `TripJpaEntity`.

### 4.2. Chuẩn hóa Chunking & Concurrency cho 3 Scheduler hiện có

| Scheduler | Thay đổi thiết kế | An toàn & Hiệu năng |
|---|---|---|
| **`EscrowSettlementScheduler`** | - Thêm method phân trang `findUnsettledTripsBefore(LocalDateTime threshold, int limit)` sắp xếp theo `ORDER BY t.operatorId ASC, t.id ASC` (gom chuyến cùng nhà xe gần nhau, thứ tự xác định).<br>- Chạy drain loop theo lô `100` chuyến, tối đa `10` lô (`1.000` chuyến/chu kỳ 60s) để tránh giữ lock quá TTL.<br>- Bọc `@DistributedScheduledLock(key = "escrow-settlement", leaseSeconds = 55)`.<br>- Nếu 1 chuyến fail do lỗi dữ liệu, cần tracking `failedTripIds` trong vòng lặp để không lặp vô hạn trên cùng 1 bản ghi lỗi trong cùng chu kỳ! | Loại bỏ hoàn toàn nguy cơ OOM khi tích tụ hàng nghìn chuyến; tránh infinite retry loop trên poisoned trip; an toàn đa replica. |
| **`BookingExpirationScheduler`** | - Giữ `findExpiredHeldBookings(now, 100)` nhưng thêm drain loop tối đa `5` lô (`500` booking/chu kỳ 30s) khi hệ thống có đột biến booking hết hạn.<br>- Bọc `@DistributedScheduledLock(key = "booking-expiration", leaseSeconds = 25)`. | Giải phóng ghế bị giữ hết hạn nhanh hơn gấp 5× trong giờ cao điểm (flash sale) mà vẫn không tràn bộ nhớ. |
| **`NotificationRetryScheduler`** | - Nâng cấp truy vấn `findFailedNotificationsForRetry` (MySQL 8.4) sang native query có `FOR UPDATE SKIP LOCKED LIMIT :limit` trong transaction ngắn chuyển trạng thái tạm hoặc giữ nguyên lô `20` kèm `@DistributedScheduledLock(key = "notification-retry", leaseSeconds = 55)`. | Ngăn 2 replica gửi trùng email/Telegram cho cùng 1 thông báo lỗi. |

---

## 5. Trụ Cột 3: Spring Batch — Job Đối Soát VNPay Cuối Ngày

### 5.1. Kiến trúc Job `vnpayReconciliationJob`

```mermaid
flowchart LR
    API["Admin Upload CSV\nPOST /api/v1/admin/payments/reconciliation-jobs"] --> HASH["Tính SHA-256 & Validate file\n(Max 10MB, UTF-8 CSV, MIME check)"]
    HASH --> DEDUP{"Trùng checksum\nhoặc đang chạy?"}
    DEDUP -- Có --> REJECT["Trả 409 CONFLICT /\nReplay run hiện có"]
    DEDUP -- Không --> RUN["Tạo bản ghi reconciliation_runs (RUNNING)\n& Launch Spring Batch Job (Async)"]

    subgraph SB["Spring Batch Job: vnpayReconciliationJob"]
        S1["Step 1: reconcileCsvStep (Chunk = 100)\nFlatFileItemReader -> VnpayRowProcessor -> DiscrepancyWriter"]
        S2["Step 2: detectMissingAtVnpayStep (Tasklet / Chunk)\nTìm payments SUCCESS trong ngày không có trong CSV"]
        S3["Step 3: finalizeReconciliationStep (Tasklet)\nTổng hợp counters -> cập nhật reconciliation_runs\n-> Gửi cảnh báo Telegram nếu discrepancy > 0"]
        S1 --> S2 --> S3
    end

    RUN --> S1
```

### 5.2. Định dạng CSV đầu vào (VNPay Settlement Statement Format)
File CSV đối soát chuẩn hóa đầu vào (có dòng header, dấu phẩy `,`, mã hóa UTF-8):

| Cột CSV | Kiểu dữ liệu | Ý nghĩa | Mapping với VeloBus (`payments`) |
|---|---|---|---|
| `vnp_TxnRef` | String (max 50) | Mã tham chiếu giao dịch gửi sang VNPay | `payments.payment_reference` |
| `vnp_TransactionNo` | String (max 100) | Mã giao dịch tại VNPay | `payments.transaction_id` |
| `vnp_Amount` | Long (đơn vị ×100 hoặc VND — cấu hình rõ theo parser) | Số tiền VNPay ghi nhận | `payments.amount` |
| `vnp_ResponseCode` | String (`"00"`, ...) | Mã kết quả giao dịch tại VNPay | So khớp với `payments.status` |
| `vnp_PayDate` | String (`yyyyMMddHHmmss`) | Thời điểm thanh toán | `payments.payment_time` |

*(Khuyến nghị chuẩn hóa `vnp_Amount` trong CSV theo đơn vị VNPay gốc ×100 hoặc VND thực tế và ghi rõ ở header/format spec — đưa vào mục Quyết định cần duyệt ở Phần 8).*

### 5.3. Ma trận phân loại chênh lệch & Quy tắc an toàn tài chính

| Mã phân loại (`discrepancy_type`) | Điều kiện phát hiện | Hành động của `ItemWriter` | Ghi chú bất biến tài chính |
|---|---|---|---|
| `MATCHED` | Có trong DB, `status == SUCCESS` (hoặc `REFUNDED` hợp lệ), số tiền khớp 100%. | Chỉ cộng bộ đếm `matched_count` (không ghi dòng rác vào bảng chênh lệch). | Không sửa bảng `payments`. |
| `STATUS_MISMATCH_PAID_AT_VNPAY` | VNPay báo thành công (`00`), nhưng DB đang `PENDING` hoặc `FAILED` (IPN bị thất lạc). | Ghi `reconciliation_discrepancies` + cập nhật `payments.reconciliation_required = true` (nếu chưa bật). | **Không tự confirm booking hay cộng ví**, tránh bán trùng ghế nếu booking đã hết hạn. |
| `AMOUNT_MISMATCH` | `vnp_TxnRef` khớp nhưng `vnpay_amount != payments.amount`. | Ghi `reconciliation_discrepancies` + bật `payments.reconciliation_required = true`. | Yêu cầu Admin kiểm tra chênh lệch tiền. |
| `MISSING_IN_SYSTEM` | `vnp_TxnRef` có trên sao kê VNPay (`00`) nhưng không tồn tại trong bảng `payments`. | Ghi `reconciliation_discrepancies` (`payment_id = NULL`). | Cảnh báo giao dịch mồ côi / sai môi trường. |
| `MISSING_AT_VNPAY` | `payments.status == SUCCESS` trong ngày `statementDate` (phương thức `VNPAY`) nhưng không xuất hiện trong CSV. | Thực hiện ở **Step 2** (`detectMissingAtVnpayStep`): ghi `reconciliation_discrepancies` + bật `payments.reconciliation_required = true`. | Phát hiện trường hợp DB ghi thành công nhưng VNPay chưa quyết toán. |

### 5.4. Fault Tolerance, SkipPolicy & Restartability
- **Chunk Size:** `100` dòng / transaction (cân bằng giữa throughput và thời gian giữ lock InnoDB).
- **SkipPolicy (`VnpayCsvSkipPolicy`):**
  - Cho phép skip `FlatFileParseException` (dòng CSV sai cột/sai định dạng số/ngày) tối đa `skipLimit = 50` dòng; mỗi dòng bị skip được ghi vào `SkipListener` (tăng `skipped_rows` trên `reconciliation_runs` và log số dòng + lý do, không dừng cả file nếu chỉ lỗi 1–2 dòng footer).
  - Nếu vượt quá `skipLimit` (ví dụ upload nhầm file không phải sao kê CSV): đánh dấu job `FAILED` và ghi rõ lý do.
- **Idempotency & Restartability:**
  - `JobParameters` gồm `runId` (ID bản ghi `reconciliation_runs`), `statementDate`, `fileChecksumSha256`.
  - Nếu cùng `fileChecksumSha256` đã hoàn tất (`COMPLETED`), từ chối chạy trùng (`409 CONFLICT` — `RECONCILIATION_FILE_ALREADY_PROCESSED`).
  - Nếu job bị chết giữa chừng do sự cố hạ tầng (OOM/restart container) ở chunk 85/200, bảng metadata `BATCH_STEP_EXECUTION` của Spring Batch lưu chính xác `read_count`, cho phép Admin restart đúng `runId` từ chunk tiếp theo mà không lặp lại các dòng đã ghi (nhờ unique key `(run_id, payment_reference, discrepancy_type)` trên `reconciliation_discrepancies`).

### 5.5. Schema CSDL cho Spring Batch & Đối soát (Migration `V6`)

1. **Spring Batch Metadata Tables (`BATCH_JOB_INSTANCE`, `BATCH_JOB_EXECUTION`, `BATCH_JOB_EXECUTION_PARAMS`, `BATCH_STEP_EXECUTION`, `BATCH_STEP_EXECUTION_CONTEXT`, `BATCH_JOB_EXECUTION_CONTEXT` và các bảng `*_SEQ`):**
   - **Bắt buộc** cấu hình `spring.batch.jdbc.initialize-schema: never` và `spring.batch.job.enabled: false` (không tự chạy job lúc khởi động app!).
   - Khởi tạo các bảng `BATCH_*` chuẩn MySQL 8 qua `DatabaseSchemaMigrationConfig` (Migration `V6`) và `environment/init.sql` để đồng bộ với quy trình migration có advisory lock `GET_LOCK` và `hibernate.ddl-auto: validate`.
2. **Bảng nghiệp vụ đối soát:**
   ```sql
   CREATE TABLE IF NOT EXISTS reconciliation_runs (
       id BIGINT AUTO_INCREMENT PRIMARY KEY,
       statement_date DATE NOT NULL,
       file_name VARCHAR(255) NOT NULL,
       file_checksum_sha256 VARCHAR(64) NOT NULL,
       triggered_by VARCHAR(100) NOT NULL,
       batch_job_execution_id BIGINT NULL,
       status VARCHAR(30) NOT NULL,           -- QUEUED | RUNNING | COMPLETED | FAILED
       total_rows INT NOT NULL DEFAULT 0,
       matched_count INT NOT NULL DEFAULT 0,
       discrepancy_count INT NOT NULL DEFAULT 0,
       skipped_count INT NOT NULL DEFAULT 0,
       error_message VARCHAR(500) NULL,
       started_at TIMESTAMP NULL,
       completed_at TIMESTAMP NULL,
       created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
       UNIQUE KEY uk_reconcile_checksum (file_checksum_sha256),
       INDEX idx_reconcile_date_status (statement_date, status)
   );

   CREATE TABLE IF NOT EXISTS reconciliation_discrepancies (
       id BIGINT AUTO_INCREMENT PRIMARY KEY,
       run_id BIGINT NOT NULL,
       payment_id BIGINT NULL,
       payment_reference VARCHAR(50) NOT NULL,
       vnpay_transaction_no VARCHAR(100) NULL,
       discrepancy_type VARCHAR(40) NOT NULL, -- STATUS_MISMATCH_PAID_AT_VNPAY | AMOUNT_MISMATCH | MISSING_IN_SYSTEM | MISSING_AT_VNPAY
       system_status VARCHAR(30) NULL,
       vnpay_response_code VARCHAR(20) NULL,
       system_amount DECIMAL(12,2) NULL,
       vnpay_amount DECIMAL(12,2) NULL,
       resolved BOOLEAN NOT NULL DEFAULT FALSE,
       created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
       UNIQUE KEY uk_discrepancy_run_ref_type (run_id, payment_reference, discrepancy_type),
       INDEX idx_discrepancy_run (run_id),
       INDEX idx_discrepancy_payment (payment_id),
       FOREIGN KEY (run_id) REFERENCES reconciliation_runs(id) ON DELETE CASCADE
   );
   ```

### 5.6. API & Bảo mật RBAC (Giữ nguyên 7 Modules × 26 Permissions)

Đề xuất các endpoint nội bộ quản trị mới đặt dưới prefix `/api/v1/admin/payments/reconciliation-jobs` (tái sử dụng chính quyền đã tồn tại trong `MOD_DASHBOARD` để **không phá vỡ** parity test 26 permissions Backend ↔ Frontend):

| Method | Endpoint | Quyền yêu cầu trong `AdminApiPermissionFilter` | Chức năng |
|---|---|---|---|
| `POST` | `/api/v1/admin/payments/reconciliation-jobs` | `PAYMENT_RECONCILE_RESOLVE` | Upload file CSV sao kê VNPay (`multipart/form-data`: `file`, `statementDate`) -> trả `202 Accepted` kèm `runId`. |
| `GET` | `/api/v1/admin/payments/reconciliation-jobs` | `PAYMENT_LIST_VIEW` | Danh sách lịch sử các đợt chạy đối soát (có phân trang). |
| `GET` | `/api/v1/admin/payments/reconciliation-jobs/{runId}` | `PAYMENT_LIST_VIEW` | Chi tiết tiến độ, số lượng khớp/lệch/skip và danh sách `reconciliation_discrepancies` (có phân trang). |
| `POST` | `/api/v1/admin/payments/reconciliation-jobs/{runId}/restart` | `PAYMENT_RECONCILE_RESOLVE` | Khởi chạy lại job bị `FAILED` từ checkpoint của Spring Batch. |

*(Lưu ý: Upload CSV bắt buộc đi qua kiểm tra dung lượng tối đa 10MB, phần mở rộng `.csv`, kiểm tra nội dung UTF-8 thuần text, và lưu tệp tạm trong thư mục được cấu hình cố định không cho phép path traversal; dọn file tạm sau khi job `COMPLETED` hoặc theo chính sách lưu trữ).*

---

## 6. Dependencies, Bảo Mật CVE & Ảnh Hưởng CI/CD

### 6.1. Dependencies cần bổ sung (`backend/pom.xml` & `ticket-start/pom.xml`)
- `org.springframework.boot:spring-boot-starter-aop` (version quản lý bởi Spring Boot 3.5.16 BOM).
- `org.springframework.boot:spring-boot-starter-batch` (Spring Batch 5.2.x theo Spring Boot 3.5.16 BOM).
- `io.micrometer:micrometer-registry-prometheus` (để endpoint `/internal/actuator/prometheus` thực sự xuất metric Prometheus).
- `org.springframework.batch:spring-batch-test` (`<scope>test</scope>`).

### 6.2. Kiểm soát CVE & CI Gate
- Sau khi thêm dependency, **bắt buộc** chạy `bash scripts/run-security-scans.sh` để xác minh OSV-Scanner trên CycloneDX SBOM không phát sinh CVE mới.
- Toàn bộ bảng mới (`admin_audit_logs`, `BATCH_*`, `reconciliation_runs`, `reconciliation_discrepancies`) được cập nhật đồng bộ trong:
  1. `environment/init.sql` (cho môi trường fresh & CI MySQL service).
  2. `DatabaseSchemaMigrationConfig.java` (`V5` cho `admin_audit_logs`, `V6` cho Spring Batch + Reconciliation tables) chạy dưới MySQL/MariaDB advisory lock `GET_LOCK('velobus_schema_migration', 30)`.
- Giữ nguyên hoặc cập nhật các ngưỡng kiểm tra Integration Test trong `.github/workflows/ci.yml` sau khi bổ sung test IT mới.

---

## 7. Kế Hoạch Triển Khai Theo Phase & Chiến Lược Kiểm Thử

| Phase | Nội dung triển khai | Kiểm thử bắt buộc (Definition of Done) |
|---|---|---|
| **Phase 1: AOP Core & JDBC/Scheduler Batching** | - Tạo 3 annotation trong `shared-kernel`: `@DistributedScheduledLock`, `@RetryOnOptimisticLock`, `@MonitorPerformance`.<br>- Implement 3 Aspect + cấu hình `@Order` trong `ticket-start`.<br>- Sửa `TripRepositoryImpl` dùng `JdbcTemplate.batchUpdate` + `rewriteBatchedStatements=true`.<br>- Thêm chunking + drain loop cho `EscrowSettlementScheduler` & `BookingExpirationScheduler`; thêm `SKIP LOCKED` cho `NotificationRetryScheduler`. | - Unit test cho 3 Aspect (xác minh thứ tự proxy, skip khi đang có lock, retry đúng `maxAttempts`, không retry `BusinessException`).<br>- Real Redis & MySQL IT chứng minh 2 luồng gọi scheduler đồng thời chỉ chạy 1 lần.<br>- Integration test xác minh batch insert 45 ghế tạo đủ 45 row và giữ nguyên `uq_trip_seat`. |
| **Phase 2: `@AdminAuditable` & Migration `V5`** | - Thêm `@AdminAuditable` + `AdminAuditAspect` (với `REQUIRES_NEW` và PII/secret redactor).<br>- Tạo `admin_audit_logs` trong `init.sql` + Migration `V5`.<br>- Gắn annotation lên 12 thao tác Admin/tài chính trọng yếu.<br>- *(Tùy chọn theo quyết định duyệt)* API `GET /api/v1/admin/audit-logs`. | - Unit test redactor (không rò rỉ password, JWT, full bank account).<br>- Integration test trên MySQL thật: xác minh cả trường hợp `SUCCESS` và trường hợp bị `BusinessException` rollback đều ghi được bản ghi audit chính xác. |
| **Phase 3: Spring Batch `vnpayReconciliationJob` & Migration `V6`** | - Thêm `spring-boot-starter-batch` + cấu hình `initialize-schema: never`, `job.enabled: false`.<br>- Migration `V6` (`BATCH_*` + `reconciliation_runs` + `reconciliation_discrepancies`) + cập nhật `init.sql`.<br>- Implement Reader/Processor/Writer, `VnpayCsvSkipPolicy`, Step 2 (`MISSING_AT_VNPAY`), Step 3 (Telegram alert).<br>- Implement Controller + cập nhật `AdminApiPermissionFilter` (tái sử dụng `PAYMENT_RECONCILE_RESOLVE` & `PAYMENT_LIST_VIEW`). | - `SpringBatchTest` (`JobLauncherTestUtils`) kiểm thử đủ 5 loại kết quả đối soát + `SkipPolicy` + duplicate checksum rejection + restart từ chunk lỗi.<br>- Real MySQL IT xác minh `payments.reconciliation_required` được bật đúng và **không** tự ý sửa số dư ví hay status booking.<br>- Security test xác minh custom role thiếu `PAYMENT_RECONCILE_RESOLVE` bị chặn `403`. |

---

## 8. Các Điểm Cần Phê Duyệt Trước Khi Code (Approval Gate)

Vui lòng xác nhận 5 quyết định sau trước khi bắt đầu Phase 1:

1. **Thứ tự & phạm vi triển khai:** Bạn muốn triển khai tuần tự **Phase 1 → Phase 2 → Phase 3** (mỗi Phase chạy đủ test + review riêng), hay gộp Phase 1 + Phase 2 chung 1 đợt?
2. **API tra cứu `admin_audit_logs` (Phase 2):**
   - *Phương án A (Khuyến nghị):* Chỉ lưu xuống DB ở Phase 2 (không mở endpoint mới, tránh đụng ma trận 26 quyền RBAC); mở UI/API tra cứu riêng khi cần.
   - *Phương án B:* Mở luôn `GET /api/v1/admin/audit-logs` (có phân trang & filter) và gắn tạm dưới quyền `SYSTEM_SETTINGS_MANAGE` trong `AdminApiPermissionFilter`.
3. **Đơn vị tiền `vnp_Amount` trong CSV đối soát (Phase 3):**
   - *Phương án A (Khuyến nghị — chuẩn VNPay thật):* Cột `vnp_Amount` theo đơn vị VNPay gốc (`VND × 100`, chia 100 khi so khớp giống `PaymentServiceImpl` hiện tại).
   - *Phương án B:* Cột `vnp_Amount` theo đơn vị `VND` trực tiếp (hỗ trợ chuẩn hóa file Excel/CSV xuất từ merchant portal).
4. **Cơ chế lưu file CSV tạm cho Restartability (Phase 3):**
   - Lưu file upload vào thư mục local cấu hình qua biến môi trường (`app.reconciliation.storage-dir`, mount Docker volume ở production) để job có thể restart từ checkpoint sau khi container khởi động lại, và tự xóa sau `N` ngày (mặc định 7 ngày). Bạn có đồng ý hướng này không?
5. **Giao diện Frontend cho VNPay Reconciliation Job (Phase 3):**
   - Đợt này tập trung **100% Backend + Unit/Integration Tests**, chưa làm UI upload CSV trên `AdminPaymentsView.vue`, hay bạn muốn bổ sung thêm mục thiết kế UI upload CSV vào Phase 3 luôn?
