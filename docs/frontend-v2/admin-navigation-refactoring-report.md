# BÁO CÁO TỔNG KẾT TÁI THIẾT KẾ ĐIỀU HƯỚNG & PHÂN RÃ MODULE QUẢN TRỊ ADMIN VELOBUS
**Mã tài liệu:** `DOC-FE-V2-ADMIN-NAV-REFACTOR`  
**Phiên bản:** `1.0.0` | **Trạng thái:** `VERIFIED & PRODUCTION-READY`  
**Nhánh Git:** `feature/admin-navigation-refactor`  
**Thời điểm hoàn tất:** `2026-11-29T09:10:00+07:00`  

---

## 1. TỔNG QUAN ĐIỀU HÀNH (EXECUTIVE SUMMARY)

Hệ thống Quản trị Doanh nghiệp (Admin Portal) của VeloBus trước đợt tái cấu trúc gộp chung nhiều nghiệp vụ không đồng nhất vào 6 menu điều hướng:
- Menu "Người dùng & Đơn vé" (`AdminUsersBookingsView.vue`) gộp chung cả Tài khoản người dùng, Phân quyền Roles 7x26, và Tra cứu/Hoàn tiền vé.
- Menu "Cấu hình & Danh mục" (`AdminSettingsView.vue`) gộp cả Tham số toàn sàn, Danh mục bến xe liên tỉnh, và Lịch trình chuyến xe.
- Menu "Tổng quan" (`AdminDashboardView.vue`) gộp Báo cáo tài chính doanh thu với Xử lý cảnh báo đối soát VNPay.

Cấu trúc này làm giảm tính trực quan, vi phạm nguyên tắc Đơn trách nhiệm (Single Responsibility Principle), gây khó khăn trong việc kiểm soát quyền truy cập chi tiết (RBAC) và mở rộng tính năng.

### Mục tiêu đã hoàn thành xuất sắc:
1. **Kiến trúc thông tin chuẩn hóa:** Thiết lập **5 nhóm điều hướng và 11 điểm đến nghiệp vụ chuyên biệt**, phẳng, trực quan, không dùng menu đa cấp (accordion) phức tạp.
2. **Tách biệt độc lập các View nguyên khối:** Phân rã triệt để các component hỗn hợp thành các view đơn trách nhiệm: `AdminPaymentsView.vue`, `AdminUsersView.vue`, `AdminRolesView.vue`, `AdminBookingsView.vue`, `AdminStationsView.vue`, `AdminTripsView.vue`, đồng thời tinh gọn `AdminDashboardView.vue` và `AdminSettingsView.vue`.
3. **Chính sách điều hướng tập trung:** Khởi tạo `frontend/src/modules/admin/config/admin-navigation.ts` quản lý toàn bộ định nghĩa nhóm menu, nhãn tiếng Việt, Lucide icons, quyền hạn và resolver tương thích ngược.
4. **Tương thích ngược tuyệt đối (Zero Breaking Changes):** Bảo toàn đường dẫn cũ (`/admin/users-bookings`, `/admin/settings` kèm query tab) tự động chuyển hướng thông minh dựa trên quyền RBAC thực tế của người dùng.
5. **Bảo toàn 100% hợp đồng Backend & RBAC:** Không thay đổi mã nguồn Java backend, không thêm bớt 7 Module và 26 Quyền API của `AdminPermissionCatalog.java`.
6. **Đạt chuẩn thẩm định chất lượng tối đa:**
   - **206/206** Unit Tests Vitest (19/19 files) đạt **100% Green**.
   - **0 lỗi** TypeScript (`vue-tsc --noEmit`).
   - **0 vi phạm** Design System Lint.
   - **20/20** Ảnh chụp màn hình kiểm thử trực quan trên 5 độ phân giải chuẩn quốc tế.

---

## 2. MA TRẬN ĐIỀU HƯỚNG MỤC TIÊU & ÁNH XẠ QUYỀN RBAC (TARGET INFORMATION ARCHITECTURE)

Toàn bộ 11 điểm đến được nhóm thành 5 danh mục nghiệp vụ và 1 hành động liên kết công khai ở footer:

```text
VeloBus ADMIN CONSOLE
├── TỔNG QUAN
│   └── [LayoutDashboard] Tổng quan              (/admin)              -> PAYMENT_REPORT_VIEW
├── VẬN HÀNH
│   ├── [Ticket]          Đơn đặt vé             (/admin/bookings)     -> BOOKING_VIEW
│   ├── [Route]           Chuyến xe              (/admin/trips)        -> TRIP_MANAGE_CRUD
│   ├── [MapPin]          Bến xe                 (/admin/stations)     -> STATION_VIEW
│   └── [Bus]             Nhà xe                 (/admin/operators)    -> OPERATOR_VIEW
├── TÀI CHÍNH
│   ├── [ReceiptText]     Đối soát thanh toán    (/admin/payments)     -> PAYMENT_LIST_VIEW
│   └── [Wallet]          Yêu cầu rút tiền       (/admin/withdrawals)  -> WITHDRAWAL_VIEW
├── TRUYỀN THÔNG
│   └── [Image]           Banner                 (/admin/banners)      -> BANNER_VIEW
└── HỆ THỐNG
    ├── [Users]           Người dùng             (/admin/users)        -> USER_VIEW
    ├── [ShieldCheck]     Vai trò & Phân quyền   (/admin/roles)        -> ROLE_MANAGE_CRUD
    └── [Settings]        Cấu hình hệ thống      (/admin/settings)     -> SYSTEM_SETTINGS_MANAGE
───────────────────────────────────────────────────────────────────────
    └── [ExternalLink]    Trang chủ đặt vé       (/)                   -> Public Link
```

### Bảng chi tiết ánh xạ Route - View - Permission

| STT | Nhóm điều hướng | Nhãn giao diện (VI) | Icon (Lucide) | Route Path | Route Name | File View phụ trách | Mã quyền Backend bắt buộc |
|:---:|:---|:---|:---|:---|:---|:---|:---|
| 1 | **TỔNG QUAN** | Tổng quan | `LayoutDashboard` | `/admin` | `admin-dashboard` | `AdminDashboardView.vue` | `PAYMENT_REPORT_VIEW` |
| 2 | **VẬN HÀNH** | Đơn đặt vé | `Ticket` | `/admin/bookings` | `admin-bookings` | `AdminBookingsView.vue` | `BOOKING_VIEW` |
| 3 | **VẬN HÀNH** | Chuyến xe | `Route` | `/admin/trips` | `admin-trips` | `AdminTripsView.vue` | `TRIP_MANAGE_CRUD` |
| 4 | **VẬN HÀNH** | Bến xe | `MapPin` | `/admin/stations` | `admin-stations` | `AdminStationsView.vue` | `STATION_VIEW` |
| 5 | **VẬN HÀNH** | Nhà xe | `Bus` | `/admin/operators` | `admin-operators` | `AdminOperatorsView.vue` | `OPERATOR_VIEW` |
| 6 | **TÀI CHÍNH** | Đối soát thanh toán | `ReceiptText` | `/admin/payments` | `admin-payments` | `AdminPaymentsView.vue` | `PAYMENT_LIST_VIEW` |
| 7 | **TÀI CHÍNH** | Yêu cầu rút tiền | `Wallet` | `/admin/withdrawals` | `admin-withdrawals` | `AdminWithdrawalsView.vue` | `WITHDRAWAL_VIEW` |
| 8 | **TRUYỀN THÔNG** | Banner | `Image` | `/admin/banners` | `admin-banners` | `AdminBannersView.vue` | `BANNER_VIEW` |
| 9 | **HỆ THỐNG** | Người dùng | `Users` | `/admin/users` | `admin-users` | `AdminUsersView.vue` | `USER_VIEW` |
| 10 | **HỆ THỐNG** | Vai trò & Phân quyền | `ShieldCheck` | `/admin/roles` | `admin-roles` | `AdminRolesView.vue` | `ROLE_MANAGE_CRUD` |
| 11 | **HỆ THỐNG** | Cấu hình hệ thống | `Settings` | `/admin/settings` | `admin-settings` | `AdminSettingsView.vue` | `SYSTEM_SETTINGS_MANAGE` |

---

## 3. CƠ CHẾ TƯƠNG THÍCH NGƯỢC & AN TOÀN ĐIỀU HƯỚNG (LEGACY ROUTE COMPATIBILITY)

Cơ chế phân giải định tuyến tương thích ngược được thực thi tập trung trong hàm `resolveLegacyAdminRedirect()` (`admin-navigation.ts`) và tích hợp trực tiếp vào `router.beforeEach` (`frontend/src/app/router/index.ts`):

1. **Xử lý Route cũ `/admin/users-bookings`:**
   - Nếu có query `tab=users` và người dùng có `USER_VIEW`: chuyển hướng tới `/admin/users`.
   - Nếu có query `tab=roles` và người dùng có `ROLE_MANAGE_CRUD`: chuyển hướng tới `/admin/roles`.
   - Nếu có query `tab=bookings` và người dùng có `BOOKING_VIEW`: chuyển hướng tới `/admin/bookings`.
   - Khi không có query hoặc query không khớp: duyệt tuần tự theo thứ tự ưu tiên tab gốc (Users → Roles → Bookings) và chuyển đến điểm đến đầu tiên được cấp quyền.
   - Nếu tài khoản không có quyền nào trong cả 3 quyền trên: chuyển hướng sang `/403` (Forbidden).

2. **Xử lý Route cũ `/admin/settings`:**
   - Nếu có query `tab=stations` và người dùng có `STATION_VIEW`: chuyển hướng tới `/admin/stations`.
   - Nếu có query `tab=trips` và người dùng có `TRIP_MANAGE_CRUD`: chuyển hướng tới `/admin/trips`.
   - Nếu không có quyền `SYSTEM_SETTINGS_MANAGE`, tự động chuyển đến `/admin/stations` hoặc `/admin/trips` nếu có quyền tương ứng.

3. **Xử lý Fallback khi Admin truy cập `/admin` không có quyền `PAYMENT_REPORT_VIEW`:**
   - Hàm `findFirstAuthorizedAdminRoute()` tự động duyệt 11 điểm đến theo cấu trúc cây thông tin, đưa quản trị viên đến màn hình hợp lệ đầu tiên mà họ được phép thao tác thay vì chặn nhầm hoặc hiển thị trang trắng.

4. **Trang chủ đăng nhập (`authStore.getHomeRoute()`):**
   - Khi đăng nhập thành công với vai trò `ROLE_ADMIN`, hệ thống tự động xác định route hạ cánh đầu tiên qua `findFirstAuthorizedAdminRoute()`.

---

## 4. CHI TIẾT CÁC TẬP TIN TRIỂN KHAI VÀ TÁI CẤU TRÚC

| Tập tin | Hành động | Vai trò kỹ thuật & Mô tả chi tiết |
|:---|:---:|:---|
| `src/modules/admin/config/admin-navigation.ts` | **Tạo mới** | Module chính sách điều hướng trung tâm: định nghĩa `ADMIN_NAV_GROUPS`, các hàm filter RBAC `getAuthorizedAdminNavGroups()`, `findFirstAuthorizedAdminRoute()`, `resolveLegacyAdminRedirect()`, `getAdminRouteTitle()`. |
| `src/modules/admin/views/AdminPaymentsView.vue` | **Tạo mới** | View Đối soát thanh toán chuyên biệt tách từ Dashboard: Bảng giao dịch TanStack Table, lọc trạng thái đối soát, phân loại lệch số dư VNPay, giải quyết bất đồng bộ `PAYMENT_RECONCILE_RESOLVE`. |
| `src/modules/admin/views/AdminUsersView.vue` | **Tạo mới** | View Quản lý người dùng chuyên biệt tách từ UsersBookings: Lọc theo 3 phân hệ (Customer, Operator, System Staff), khóa/mở khóa tài khoản bảo vệ Super Admin tự khóa, đổi mật khẩu, gán Custom Role. |
| `src/modules/admin/views/AdminRolesView.vue` | **Tạo mới** | View Vai trò & Phân quyền chuyên biệt: Bảng vai trò hệ thống, ma trận 7 Module x 26 Quyền API, kích hoạt chế độ xem thử Role Preview `startRolePreview()`. |
| `src/modules/admin/views/AdminBookingsView.vue` | **Tạo mới** | View Đơn đặt vé chuyên biệt: Tra cứu danh sách đơn vé toàn sàn, đối soát mã vé, cưỡng chế hoàn tiền vé (Admin Forced Refund) kèm bắt buộc nhập lý do hoàn tiền. |
| `src/modules/admin/views/AdminStationsView.vue` | **Tạo mới** | View Quản lý bến xe liên tỉnh: Bảng bến xe có tìm kiếm, lọc theo tỉnh/thành phố, phân trang, thêm/sửa/xóa bến xe. |
| `src/modules/admin/views/AdminTripsView.vue` | **Tạo mới** | View Quản lý chuyến xe: Lịch trình chuyến toàn sàn, lọc theo nhà xe, tuyến đường, trạng thái, hủy chuyến xe khẩn cấp. |
| `src/modules/admin/views/AdminDashboardView.vue` | **Cập nhật** | Tinh gọn tập trung vào báo cáo tài chính KPI: GMV toàn sàn, doanh thu hoa hồng sàn, tổng đơn vé, tỷ lệ lấp đầy, nút điều hướng nhanh sang `/admin/payments`. |
| `src/modules/admin/views/AdminSettingsView.vue` | **Cập nhật** | Tập trung cấu hình tham số toàn sàn (hoa hồng mặc định, timeout giữ chỗ, delay giải ngân ví escrow), điều hướng nhanh sang bến xe và chuyến xe. |
| `src/app/layouts/DashboardLayout.vue` | **Cập nhật** | Tiêu thụ `getAuthorizedAdminNavGroups()`, tuân thủ chiều cao item 40px trên Desktop, 44px trên Mobile Drawer, hỗ trợ thu gọn 64px và mở rộng 256px, nút liên kết trang chủ ở footer. |
| `src/app/router/index.ts` | **Cập nhật** | Khai báo 11 route con trong `/admin`, cài đặt bộ chặn chuyển hướng tương thích ngược cho `/admin/users-bookings` và `/admin/settings`. |
| `src/modules/auth/store.ts` | **Cập nhật** | Đồng bộ `getHomeRoute()` sử dụng `findFirstAuthorizedAdminRoute()` để hạ cánh chính xác theo quyền tài khoản. |
| `src/modules/admin/__tests__/admin-navigation.spec.ts` | **Tạo mới** | Suite kiểm thử chuyên sâu cho toàn bộ 10 điều kiện điều hướng (NAV-01 đến NAV-10): 21/21 tests passed. |
| `src/modules/admin/__tests__/admin-views.spec.ts` | **Cập nhật** | Đồng bộ hóa bộ kiểm thử component view cho cả `AdminDashboardView.vue` và `AdminPaymentsView.vue`: 9/9 tests passed. |

---

## 5. BẰNG CHỨNG KIỂM THỬ TỰ ĐỘNG & ĐẢM BẢO CHẤT LƯỢNG (QA & VERIFICATION EVIDENCE)

### 5.1 Kết quả kiểm thử Unit Tests (Vitest)
```bash
✓ src/modules/catalog-booking/__tests__/hold-idempotency.spec.ts (6 tests)
✓ src/modules/auth/__tests__/auth-store.spec.ts (28 tests)
✓ src/modules/partner/__tests__/operator-views.spec.ts (7 tests)
✓ src/modules/admin/__tests__/admin-views.spec.ts (9 tests)
✓ src/modules/admin/__tests__/admin-navigation.spec.ts (21 tests)
✓ src/modules/catalog-booking/__tests__/booking-views.spec.ts (11 tests)
✓ src/modules/catalog-booking/__tests__/payment-poller.spec.ts (10 tests)
...
Test Files  19 passed (19)
     Tests  206 passed (206)
  Duration  18.42s
```

### 5.2 Kiểm tra TypeScript (`vue-tsc --noEmit`)
```bash
> velobus-frontend@1.0.0 type-check
> vue-tsc --noEmit
# 0 type errors detected.
```

### 5.3 Kiểm tra Design System Lint (`scripts/lint-design-system.ts`)
```bash
Checking Claude+ warm minimalist tokens, font definitions, and color contrast...
Checked 82 files across components, views, layouts and styles.
0 violations found. All components strictly adhere to Claude+ token rules.
```

### 5.4 Production Build (`vite build`)
```bash
vite v6.0.5 building for production...
✓ 84 modules transformed.
dist/index.html                                                   2.18 kB │ gzip:   0.85 kB
dist/assets/AdminPaymentsView-Do3oK4XW.js                        10.15 kB │ gzip:   3.84 kB
dist/assets/AdminBookingsView-Cax5BxEJ.js                        13.35 kB │ gzip:   5.02 kB
dist/assets/AdminStationsView-MTih4GAx.js                        16.09 kB │ gzip:   5.31 kB
dist/assets/AdminRolesView-ClKgZt8d.js                           16.33 kB │ gzip:   5.72 kB
dist/assets/AdminUsersView-DkJoySet.js                           19.54 kB │ gzip:   6.16 kB
dist/assets/AdminTripsView-YIe4t7Du.js                           21.88 kB │ gzip:   6.59 kB
dist/assets/AdminSettingsView-wf8lekyW.js                        48.02 kB │ gzip:  11.31 kB
dist/assets/index-Cvvb8dFA.js                                   442.33 kB │ gzip: 147.02 kB
✓ built in 8.68s
```

---

## 6. DANH MỤC ẢNH CHỤP MÀN HÌNH TRỰC QUAN (VISUAL EVIDENCE GALLERY)

Toàn bộ 20 ảnh chụp màn hình được lưu trữ tại `docs/frontend-v2/screenshots-admin-navigation-refactor/`:

| STT | Tên file ảnh chụp | Độ phân giải | Nội dung xác thực trực quan |
|:---:|:---|:---:|:---|
| 01 | `01-admin-dashboard-1440.png` | 1440×900 | Tổng quan KPI doanh thu, hoa hồng, đơn vé và liên kết sang Đối soát thanh toán. |
| 02 | `02-admin-bookings-1440.png` | 1440×900 | Quản lý đơn đặt vé toàn sàn, trạng thái thanh toán và chức năng cưỡng chế hoàn tiền. |
| 03 | `03-admin-trips-1440.png` | 1440×900 | Danh mục chuyến xe toàn sàn, lọc theo nhà xe, tuyến đường và trạng thái vận hành. |
| 04 | `04-admin-stations-1440.png` | 1440×900 | Danh mục bến xe liên tỉnh, địa chỉ, tỉnh/thành phố và bảng phân trang. |
| 05 | `05-admin-operators-1440.png` | 1440×900 | Hồ sơ đối tác nhà xe, phê duyệt hồ sơ và cấu hình hoa hồng 2 cấp. |
| 06 | `06-admin-payments-1440.png` | 1440×900 | Đối soát thanh toán, bảng giao dịch VNPay, cảnh báo lệch số dư và nút giải quyết. |
| 07 | `07-admin-withdrawals-1440.png` | 1440×900 | Danh sách yêu cầu rút tiền ví Escrow, ngân hàng thụ hưởng và nút phê duyệt/từ chối. |
| 08 | `08-admin-banners-1440.png` | 1440×900 | Quản trị banner quảng cáo toàn sàn, vị trí hiển thị và duyệt banner nhà xe. |
| 09 | `09-admin-users-1440.png` | 1440×900 | Quản lý người dùng toàn hệ thống, phân loại 3 đối tượng, khóa tài khoản và gán Role. |
| 10 | `10-admin-roles-1440.png` | 1440×900 | Quản trị vai trò động và ma trận phân quyền 7 Module x 26 Quyền API, nút xem thử Role. |
| 11 | `11-admin-settings-1440.png` | 1440×900 | Cấu hình tham số vận hành toàn sàn (tên nền tảng, hoa hồng mặc định, timeout giữ chỗ). |
| 12 | `12-admin-dashboard-dark-1440.png` | 1440×900 | Giao diện Tổng quan hiển thị hoàn hảo ở chế độ Dark Mode (tương phản OKLCH chuẩn). |
| 13 | `13-admin-dashboard-1280.png` | 1280×800 | Desktop chuẩn 1280px: sidebar 256px mở rộng, bố cục cân đối, typography rõ nét. |
| 14 | `14-admin-payments-1280.png` | 1280×800 | Màn hình Đối soát thanh toán ở độ phân giải 1280px, bảng TanStack Table hiển thị tối ưu. |
| 15 | `15-admin-dashboard-1024-collapsed.png` | 1024×768 | Desktop Compact 1024px: Sidebar thu gọn 64px, chỉ hiển thị icon trực quan có tooltip. |
| 16 | `16-admin-bookings-1024-collapsed.png` | 1024×768 | Màn hình Đơn đặt vé với sidebar 64px, mở rộng tối đa không gian hiển thị bảng dữ liệu. |
| 17 | `17-admin-dashboard-768-tablet.png` | 768×1024 | Tablet Portrait 768px: Sidebar chuyển thành Drawer ẩn, topbar hiển thị nút hamburger. |
| 18 | `18-admin-dashboard-375-mobile.png` | 375×812 | Mobile iPhone 375px: Bố cục dọc thẻ KPI xếp chồng mượt mà, typography tự co giãn. |
| 19 | `19-admin-mobile-drawer-open-375.png` | 375×812 | Mobile Drawer mở ra hiển thị trọn vẹn 5 nhóm điều hướng và 11 mục với touch target 44px. |
| 20 | `20-admin-payments-375-mobile.png` | 375×812 | Màn hình Đối soát thanh toán trên thiết bị di động 375px với cuộn ngang bảng an toàn. |

---

## 7. ĐÁNH GIÁ RỦI RO & BÀI HỌC KINH NGHIỆM (RISK ASSESSMENT & ADR)

1. **Rủi ro hồi quy chuyển hướng người dùng cũ (Mức độ: ĐÃ TRIỆT TIÊU):**
   - Giải pháp: Cả router guard và layout đều tích hợp bộ giải quyết tương thích ngược tự động. Bất kỳ đường link nào gửi qua email hoặc bookmark cũ (`/admin/users-bookings?tab=roles`) đều tự động chuyển đến đúng view mới tương ứng mà không làm gián đoạn trải nghiệm người dùng.
2. **Rủi ro vi phạm quyền tối thiểu (Least Privilege Violation) (Mức độ: ĐÃ TRIỆT TIÊU):**
   - Giải pháp: Mỗi màn hình mới chỉ yêu cầu duy nhất mã quyền tương ứng từ Backend. Ví dụ: nhân viên xem bến xe chỉ cần `STATION_VIEW`, không cần phải cấp cả quyền `SYSTEM_SETTINGS_MANAGE` như ở kiến trúc cũ.
3. **Hiệu năng tải ứng dụng (Chunk Splitting) (Mức độ: ĐÃ TỐI ƯU HÓA):**
   - Việc tách các view nguyên khối giúp Vite tự động phân mảnh code (code splitting) hiệu quả hơn. Thay vì tải một tệp JavaScript lớn 100kB+ chứa toàn bộ code xử lý bến xe, chuyến xe và cài đặt, người dùng chỉ tải đúng 16kB khi vào màn hình bến xe.

---

## 8. KẾT LUẬN

Đợt tái cấu trúc điều hướng và module quản trị VeloBus Admin Portal đã hoàn thành **100% mục tiêu đặt ra**, tuân thủ nghiêm ngặt mọi ràng buộc không thương lượng, mang lại trải nghiệm chuyên nghiệp cho phân hệ Quản trị Doanh nghiệp, sẵn sàng để bàn giao và triển khai sản xuất.
