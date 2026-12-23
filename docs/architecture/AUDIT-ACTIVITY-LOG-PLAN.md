# AUDIT-001 – HỆ THỐNG NHẬT KÝ HOẠT ĐỘNG (ACTIVITY & AUDIT LOG) CHO ADMIN, OPERATOR & CUSTOMER

**Phiên bản:** 1.0  
**Trạng thái:** Approved & Implementing  
**Phạm vi:** Backend (Spring Boot Multi-Module) + Database (V10 Migration) + Frontend (Vue 3 Admin / Operator / Customer)

---

## 1. MỤC TIÊU & QUYẾT ĐỊNH THIẾT KẾ ĐÃ CHỐT

1. **Phạm vi 3 nhóm đối tượng:**
   - **Admin:** Xem nhật ký toàn hệ thống, phân thành **3 tab/màn con theo 3 role chính** (`Customer` | `Operator` | `Admin`). Có cấu hình số ngày lưu trữ (`Retention`).
   - **Operator:** Xem lịch sử thao tác của **chính mình** trên cổng Operator (lọc cứng theo `actorUserId` từ JWT).
   - **Customer:** Xem lịch sử thao tác của **chính mình** trên cổng Customer (lọc cứng theo `actorUserId` từ JWT).
2. **Phạm vi hành động được ghi:**
   - Chỉ ghi các hành động **thay đổi dữ liệu & xác thực** (`POST`, `PUT`, `PATCH`, `DELETE`: đăng nhập, đổi mật khẩu, liên kết Telegram, đặt/hủy vé, thanh toán, tạo/sửa/xóa/khôi phục chuyến, xe, tài xế, bến xe, banner, nhà xe, rút tiền, phân quyền...).
   - **Bỏ qua** các thao tác đọc/tra cứu (`GET`).
3. **Cấu trúc hiển thị theo từng cổng:**
   - **Admin Portal:** `Thời gian`, `Actor`, `Role`, `Hành động (Action)`, `Đối tượng (ResourceType / ResourceId)`, `Kết quả (Outcome)`, `IP`, `URI`, `Tóm tắt (summaryJson)`, kèm **So sánh thay đổi (`diffJson`: before → after)** cho các nghiệp vụ nhạy cảm.
   - **Operator Portal & Customer Portal:** `Thời gian`, `Actor`, `Hành động (Action)`, `Đối tượng (ResourceType / ResourceId)`, `Kết quả (Outcome)`, `IP`, `URI`, `Tóm tắt (summaryJson)` (ẩn cột `Role`).
4. **Chiến lược Diff (Phương án B – Hybrid):**
   - Mặc định dùng `summaryJson` (payload đầu vào đã redact các trường nhạy cảm + kết quả).
   - Bổ sung `diffJson` (`{"before": {...}, "after": {...}}`) cho **3 nhóm nghiệp vụ nhạy cảm nhất**:
     1. Thay đổi hoa hồng (`OPERATOR_COMMISSION_UPDATE`, `GLOBAL_COMMISSION_UPDATE`).
     2. Thay đổi trạng thái chuyến xe / nhà xe (`TRIP_STATUS_UPDATE`, `OPERATOR_APPROVE`, `OPERATOR_REJECT`, `OPERATOR_SUSPEND`).
     3. Thay đổi quyền RBAC (`USER_ROLE_ASSIGN`, `ROLE_CREATE`, `ROLE_UPDATE`).
5. **Phân quyền RBAC & Retention:**
   - Bổ sung Module #8 **`MOD_AUDIT_LOGS`** vào `AdminPermissionCatalog`:
     - `AUDIT_LOG_VIEW`: `GET /api/v1/admin/audit-logs*` — Xem nhật ký hệ thống (3 tab Customer / Operator / Admin).
     - `AUDIT_LOG_CONFIG`: `PUT /api/v1/admin/audit-logs/retention` — Cấu hình thời gian lưu trữ.
   - Map Fail-Closed vào `AdminApiPermissionFilter.ENDPOINT_RULES`.
   - **Retention:** Mặc định tối đa **3 ngày** (`AUDIT_LOG_RETENTION_DAYS = 3` trong `system_settings`), cho phép Admin cấu hình trong khoảng `1–90` ngày. Job `@Scheduled` tự động dọn log quá hạn.
   - **Tính bất biến:** Không cung cấp API xóa tay từng dòng log.

---

## 2. KIẾN TRÚC DATABASE (MIGRATION V10)

Mở rộng bảng `admin_audit_logs` (không phá vỡ dữ liệu V5 hiện có):
- Thêm cột `actor_scope VARCHAR(20) NOT NULL DEFAULT 'ADMIN'` (`ADMIN`, `OPERATOR`, `CUSTOMER`).
- Thêm cột `diff_json TEXT NULL` (lưu JSON `before -> after` cho Phương án B).
- Thêm index:
  - `idx_audit_scope_created (actor_scope, created_at)`
  - `idx_audit_user_scope_created (actor_user_id, actor_scope, created_at)`
- Seed key `AUDIT_LOG_RETENTION_DAYS = '3'` vào bảng `system_settings` (nếu chưa tồn tại).

---

## 3. KIẾN TRÚC BACKEND & GHI NHẬN LOG

1. **Annotation & Context Passing (`shared-kernel`):**
   - Giữ `@AdminAuditable` (hoặc bổ sung thuộc tính `scope()` tùy chọn, mặc định suy luận thông minh từ URI `/api/v1/admin/**` → `ADMIN`, `/api/v1/partners/**` → `OPERATOR`, còn lại → xác định từ role chính `CUSTOMER`/`OPERATOR`/`ADMIN`).
   - Tạo `AuditDiffContext` (ThreadLocal an toàn, tự `clear()` trong `finally` của `AdminAuditAspect`) để các Service nhạy cảm ghi nhận `AuditDiffContext.record(beforeMap, afterMap)` mà không cần thay đổi chữ ký method hay vi phạm Clean Architecture.
   - Tạo `AuditLogWritePort` hoặc giữ `AdminAuditAspect` tại `ticket-start` bọc toàn bộ Controller ghi dữ liệu ở các module `identity`, `catalog`, `partner`, `booking`, `payment`, `notification`.
2. **Xử lý trường hợp Auth (Login / Register / Logout):**
   - Khi `POST /api/v1/auth/login` chạy, `SecurityContextHolder` ban đầu chưa có user; `AdminAuditAspect` sẽ đọc fallback username từ `result` (response DTO) hoặc tham số request (đã redact password) nếu `SecurityContext` là anonymous.
3. **API Tra cứu & Retention:**
   - **Admin:**
     - `GET /api/v1/admin/audit-logs?scope=CUSTOMER|OPERATOR|ADMIN&outcome=&action=&keyword=&from=&to=&page=0&size=20`
     - `GET /api/v1/admin/audit-logs/retention`
     - `PUT /api/v1/admin/audit-logs/retention` (body `{ "retentionDays": 3 }`, validate `1..90`)
   - **Operator:**
     - `GET /api/v1/partners/activity-logs?outcome=&action=&keyword=&from=&to=&page=0&size=20` (cứng `actorUserId = currentUserId`, `actorScope = OPERATOR`, DTO không trả `actorRoles` và `diffJson`).
   - **Customer:**
     - `GET /api/v1/auth/me/activity-logs?outcome=&action=&keyword=&from=&to=&page=0&size=20` (cứng `actorUserId = currentUserId`, `actorScope = CUSTOMER`, DTO không trả `actorRoles` và `diffJson`).
4. **Retention Scheduler (`AuditLogRetentionScheduler`):**
   - Chạy định kỳ mỗi giờ (`@Scheduled(fixedDelay = 3600000)`), đọc `AUDIT_LOG_RETENTION_DAYS` từ `system_settings` (fallback `3`, clamp `1..90`), xóa `DELETE FROM admin_audit_logs WHERE created_at < NOW() - INTERVAL ? DAY`.

---

## 4. KIẾN TRÚC FRONTEND

1. **Admin Portal (`/admin/audit-logs`):**
   - Thêm link `Nhật ký hoạt động` vào [AdminLayout.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/app/layouts/AdminLayout.vue) (ẩn nếu Custom Admin không có `AUDIT_LOG_VIEW`).
   - Trang `AdminAuditLogsView.vue`:
     - **3 Tab phân tách theo 3 role chính:** `Khách hàng (Customer)` | `Nhà xe (Operator)` | `Quản trị viên (Admin)`.
     - Bộ lọc: Từ khóa (actor, resourceId, URI), Action, Outcome (`SUCCESS`/`FAILED`), Khoảng ngày.
     - Bảng hiển thị đầy đủ cột: Thời gian, Actor, Role, Hành động, Đối tượng, Kết quả, IP, URI, Chi tiết (`summaryJson` + `diffJson` before → after dạng modal/drawer dễ đọc).
     - Khối cấu hình **Retention (Số ngày lưu trữ)**: hiển thị giá trị hiện tại (mặc định 3 ngày), cho phép sửa nếu có quyền `AUDIT_LOG_CONFIG`.
2. **Operator Portal (`/operator/activity-logs`):**
   - Thêm link `Nhật ký hoạt động` vào [OperatorLayout.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/app/layouts/OperatorLayout.vue).
   - Trang `OperatorActivityLogsView.vue`: 8 cột (không có cột Role), lọc theo action/outcome/ngày, xem chi tiết `summaryJson`.
3. **Customer Portal (`/my-activity` hoặc tab trong Profile):**
   - Thêm link `Lịch sử hoạt động` vào [CustomerLayout.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/app/layouts/CustomerLayout.vue) (menu tài khoản).
   - Trang `CustomerActivityLogsView.vue`: 8 cột (không có cột Role), lọc theo action/outcome/ngày, xem chi tiết `summaryJson`.
