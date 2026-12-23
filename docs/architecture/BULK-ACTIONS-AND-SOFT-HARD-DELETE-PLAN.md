# BULK-ACTIONS-AND-SOFT-HARD-DELETE-PLAN

> **Trạng thái:** Draft Specification & Gap Audit (Chưa triển khai code)  
> **Phạm vi:** Admin Portal (`/admin/**`) & Operator Portal (`/operator/**`) — Frontend & Backend  
> **Nguyên tắc cốt lõi:** Soft Delete theo RBAC (`PERM_*` / `ROLE_OPERATOR` Tenant Isolation); **Hard Delete chỉ dành cho Super Admin gốc (`ROLE_ADMIN` không mang `CUSTOM_ROLE_*`) và tuyệt đối không đưa vào danh mục phân quyền**.

---

## 1. Kiến trúc Phân quyền & Vòng đời Xóa (Soft vs Hard Delete)

| Hành động | Ai được phép | Cơ chế bảo vệ Backend | Hiển thị Frontend |
|---|---|---|---|
| **Thêm nhiều / Sửa nhiều** | Admin có `PERM_*` tương ứng; Operator (chỉ tài nguyên của mình) | `AdminApiPermissionFilter` (`ENDPOINT_RULES`); `PartnerController` (`operator_id = currentOperatorId`) | Hiển thị theo `hasPermission(...)` / `ROLE_OPERATOR` |
| **Soft Delete nhiều & Restore** | Admin có `PERM_*` xóa/quản lý; Operator (chỉ tài nguyên của mình) | Set `deleted_at = NOW()`, `deleted_by = actorId`; giữ toàn vẹn sổ cái | Tab/Bộ lọc **"Đang hoạt động"** & **"Đã xóa mềm (Thùng rác)"** + nút Khôi phục |
| **Hard Delete (Đơn lẻ / Nhiều)** | **CHỈ Super Admin gốc** (`ROLE_ADMIN` không có `CUSTOM_ROLE_*`) | **Không** thêm vào `AdminPermissionCatalog` (`permissions-catalog`), **không** map vào `ENDPOINT_RULES` $\rightarrow$ `AdminApiPermissionFilter` Fail-Closed `403` với mọi Custom Admin; cộng thêm guard `!isCustomAdminRole` tại Service/Controller | Chỉ render khi `isSuperAdmin === true` (từ `useAdminPermissions()`) |

---

## 2. Lỗ hổng hiện tại trong Codebase (Đã xác minh thực tế)

### 2.1. Lỗ hổng Database & Schema (`environment/init.sql`, `DatabaseSchemaMigrationConfig.java`)
1. **Chưa có cột Soft Delete:** Cả 8 bảng mục tiêu (`stations`, `trips`, `bus_operators`, `vehicles`, `drivers`, `banners`, `users`, `system_roles`) đều **chưa có** cột `deleted_at` / `deleted_by`.
2. **Xung đột `UNIQUE` constraint khi Soft Delete:** Các cột `UNIQUE` sau sẽ chặn việc tạo lại bản ghi trùng mã/tên sau khi bản ghi cũ bị soft-delete:
   - `stations.code`
   - `trips.trip_code`
   - `bus_operators.user_id`, `bus_operators.tax_code`
   - `vehicles.plate_number`
   - `users.username`, `users.email`
   - `system_roles.code`
   - **Giải pháp:** Thêm cột sinh tự động `active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL` và chuyển các unique index trên thành `UNIQUE (<col>, active_flag)` (MySQL cho phép nhiều giá trị `NULL` cùng tồn tại).

### 2.2. Lỗ hổng Bảo mật, Hard Delete & Toàn vẹn Dữ liệu (CRITICAL)
1. **Custom Admin hiện gọi được Hard Delete:** Trong `AdminApiPermissionFilter.ENDPOINT_RULES`, các endpoint `DELETE /api/v1/admin/partners/operators/*`, `banners/*`, `users/*`, `roles/*`, `stations/*`, `trips/*` đang map vào quyền CRUD thường (`*_CREATE_UPDATE`, `*_DELETE`, `TRIP_MANAGE_CRUD`). Cần đổi các `DELETE` thường thành **Soft Delete**, và tách riêng `DELETE .../hard` & `POST .../bulk-hard-delete` cho **Super Admin gốc**.
2. **Thiếu FK ở tầng DB gây xóa nhầm dữ liệu sổ cái/mồ côi:**
   - Trong `environment/init.sql`, các quan hệ `bookings.user_id`, `bookings.trip_id`, `trips.operator_id`, `trips.vehicle_id`, `wallet_transactions.trip_id/booking_id`, `banners.operator_id` **không có Foreign Key ở DB**.
   - Các hàm `deleteTrip`, `deleteUser`, `deleteOperatorByAdmin` hiện chỉ dựa vào `catch DataIntegrityViolationException` nên **không chặn được** việc xóa `Trip` đang có `Booking`/`WalletTransaction` (và sẽ `ON DELETE CASCADE` bay luôn bảng `seats`), hoặc xóa `User` đang có `Booking`/`AdminAuditLog`.
   - **Giải pháp:** Bắt buộc kiểm tra tường minh (explicit pre-delete queries) ở tầng Application Service trước khi Hard Delete:
     - `Station`: chặn nếu có `trips` tham chiếu.
     - `Trip`: chặn nếu có `bookings`, `wallet_transactions`, `settlement_status != 'UNSETTLED'`, `status == DEPARTED`, hoặc đang giữ ghế.
     - `Operator`: chặn nếu có `operator_wallets`, `wallet_transactions`, `withdrawal_requests`, `trips`, `vehicles`, `drivers`, `banners`.
     - `Vehicle`: chặn nếu có `trips` tham chiếu.
     - `Driver`: chặn nếu có chuyến `SCHEDULED` hoặc lịch sử phân công.
     - `User`: chặn nếu có `bookings`, `bus_operators`, `withdrawal_requests`, `admin_audit_logs`.
     - `Role`: giữ nguyên check `!isSystemDefault()` và `countByRoleCode == 0`.
3. **Thiếu API & Nguy cơ IDOR ở Operator (`PartnerController.java`):**
   - Hiện chưa có `DELETE` hay bất kỳ bulk endpoint nào cho `vehicles`, `drivers`, `banners`, `trips` của Operator.
   - Mọi bulk query/mutation của Operator bắt buộc lọc `(id IN :ids AND operator_id = :currentOperatorId)` và **Fail-Closed** (từ chối cả request với `403`/`404` nếu `matchedCount != requestedUniqueIds.size()`).
4. **Lỗ hổng Audit Log (`AdminAuditAspect.java`):**
   - `SAFE_DTO_ALLOWLIST_KEYS` chưa có các key `ids`, `items`, `targetIds`, `hardDelete`, `restore`, `softDelete` $\rightarrow$ sẽ bị redact thành `[REDACTED]` trong `admin_audit_logs.summary_json`. Cần bổ sung allowlist để lưu đầy đủ dấu vết bulk action.

### 2.3. Lỗ hổng Frontend (`DataTable.vue`, Views & RBAC UI)
1. **Không đồng nhất component bảng:** `8/9` views cần làm (`AdminStationsView`, `AdminTripsView`, `AdminOperatorsView`, `AdminBannersView`, `AdminRolesView`, `FleetAndDriversView`, `OperatorTripsView`, `OperatorBannersView`) chưa dùng `DataTable.vue` (đang dùng shadcn `Table`, raw `<table>` hoặc Card Grid).
2. **Bug trong `DataTable.vue`:** `emitSelectedRows()` bị gọi 2 lần mỗi khi đổi selection (trong `onRowSelectionChange` và `watch(rowSelection)`), và `rowSelection` không tự clear khi `manualPagination` đổi trang hoặc `data` thay đổi.
3. **Thiếu guard `isSuperAdmin` trên UI:** Chỉ `AdminUsersView` và `AdminRolesView` đang kiểm tra `isSuperAdmin` từ `useAdminPermissions()`. Các view `AdminStationsView`, `AdminTripsView`, `AdminOperatorsView`, `AdminBannersView` chưa import `isSuperAdmin`.

---

## 3. Kế hoạch Chia Sub-Agent Thực hiện & Kiểm chứng

```text
Phase 1 (DB & Entities) ──▶ Phase 2 (Backend RBAC, Bulk APIs & Audit) ──▶ Phase 3 (Frontend DataTable & Bulk UI) ──▶ Phase 4 (Review & QA Gate)
```

| Phase | Sub-Agent phụ trách | Nhiệm vụ cụ thể | Đầu ra & Tiêu chí kiểm chứng |
|---|---|---|---|
| **Phase 1** | **Sub-Agent 1: DB & Domain Engineer** | - Viết migration `V9` trong `DatabaseSchemaMigrationConfig.java` + đồng bộ `init.sql`: thêm `deleted_at`, `deleted_by`, `active_flag` + composite `UNIQUE` keys.<br>- Cập nhật 8 `*JpaEntity` và các repository query mặc định lọc `deleted_at IS NULL`. | - `mvn test-compile` pass.<br>- Test tạo lại bản ghi trùng mã/biển số sau khi soft-delete thành công. |
| **Phase 2** | **Sub-Agent 2: Backend API, RBAC & Security Engineer** | - Đổi `DELETE` thường -> Soft Delete; thêm `/restore`, `/bulk-*`, `/bulk-hard-delete` (Super Admin Only).<br>- Giữ Hard Delete **ngoài** `AdminPermissionCatalog` & `ENDPOINT_RULES`, thêm guard `!isCustomAdminRole` + pre-delete ledger/FK checks.<br>- Bổ sung API Soft-Delete/Bulk cho `PartnerController` kèm IDOR check (`operator_id`).<br>- Cập nhật `SAFE_DTO_ALLOWLIST_KEYS` trong `AdminAuditAspect.java`. | - Custom Admin gọi `/hard` $\rightarrow$ `403`.<br>- Super Admin gọi `/hard` trên dữ liệu có Booking/Wallet $\rightarrow$ `409/400` chặn an toàn.<br>- Operator gửi ID nhà xe khác $\rightarrow$ `403/404`. |
| **Phase 3** | **Sub-Agent 3: Frontend Table & Bulk UX Engineer** | - Fix double-emit & pagination reset trong `DataTable.vue`, thêm slot `BulkActionBar` & cột `select` chuẩn.<br>- Chuẩn hóa bảng cho các views Admin & Operator, thêm filter `Thùng rác (Đã xóa mềm)` + nút `Khôi phục`.<br>- Guard nút **"Xóa vĩnh viễn"** bằng `isSuperAdmin === true` trên tất cả Admin views. | - `npm run type-check`, `npx vitest run`, `npm run build` pass.<br>- Custom Admin & Operator không thấy nút Hard Delete. |
| **Phase 4** | **Sub-Agent 4: `implementation-reviewer` & `feature-qa` (Song song)** | - `implementation-reviewer`: Audit code/diff về RBAC Fail-Closed, IDOR, Pre-delete ledger invariants, Audit log.<br>- `feature-qa`: Chạy test kịch bản phân quyền, soft-delete/restore, tạo lại bản ghi trùng mã, hard-delete bị chặn khi có FK/sổ cái. | - 0 finding Critical/High.<br>- Toàn bộ test backend & frontend pass. |
