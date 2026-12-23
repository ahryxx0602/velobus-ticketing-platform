# 🖥️ VeloBus Frontend — Giao Diện Nền Tảng Premium Mobility SaaS

<p align="center">
  🌐 <b><a href="README.md">English</a></b> | <b><a href="README.vi.md">Tiếng Việt</a></b>
</p>

[![Vue 3](https://img.shields.io/badge/Vue-3.5-4FC08D?style=for-the-badge&logo=vuedotjs&logoColor=white)](https://vuejs.org/)
[![Vite](https://img.shields.io/badge/Vite-6.0.5-646CFF?style=for-the-badge&logo=vite&logoColor=white)](https://vitejs.dev/)
[![Shadcn Vue](https://img.shields.io/badge/Shadcn_Vue-Reka_UI-000000?style=for-the-badge&logo=radixui&logoColor=white)](https://www.shadcn-vue.com/)
[![Tailwind CSS](https://img.shields.io/badge/TailwindCSS-3.4.17-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)](https://tailwindcss.com/)
[![Pinia](https://img.shields.io/badge/Pinia-2.3.0-FFE57F?style=for-the-badge&logo=pinia&logoColor=black)](https://pinia.vuejs.org/)
[![Leaflet](https://img.shields.io/badge/Leaflet-1.9.4-199900?style=for-the-badge&logo=leaflet&logoColor=white)](https://leafletjs.com/)
[![Playwright](https://img.shields.io/badge/Playwright-E2E%20Tests%20(177%20Passed)-2EAD33?style=for-the-badge&logo=playwright&logoColor=white)](https://playwright.dev/)
[![Vitest](https://img.shields.io/badge/Vitest-Unit%20Tests%20(225%20Passed)-729B1B?style=for-the-badge&logo=vitest&logoColor=white)](https://vitest.dev/)

Giao diện web hiện đại, hiệu năng cao của nền tảng bán vé xe khách liên tỉnh và quản trị đội xe đa đối tác **VeloBus**. Được xây dựng trên nền tảng **Vue 3.5 (Composition API)**, **TypeScript**, **Reka UI / Shadcn Vue**, **TanStack Table v9** và **Tailwind CSS**, hệ thống chuyển hóa các quy chuẩn nghiệp vụ phức tạp thành hệ thống thiết kế **Claude+ Warm Minimalist Enterprise Mobility**.

---

## 🎨 Hệ Thống Thiết Kế UI/UX

Giao diện áp dụng hệ thống thiết kế **Claude+ Warm Minimalist Enterprise Mobility**, tối ưu cho vận hành mật độ dữ liệu cao và tương phản động chuẩn WCAG 2.1 AA (&ge; 4.5:1):
- **Design Primitives:** Kiến trúc headless Reka UI & Shadcn Vue, TanStack Table v9, Lucide Icons và Vue Sonner (đã gỡ bỏ hoàn toàn PrimeVue).
- **Theme Engine:** Tùy biến theme runtime (`public/theme-init.js` + `useTheme.ts`) hỗ trợ Light/Dark mode, mật độ hiển thị và bảng màu thương hiệu.
- **Typography:** `Be Vietnam Pro` / `Outfit` và `Geist Mono` với chuẩn `font-variant-numeric: tabular-nums` cho toàn bộ số tiền, đồng hồ đếm ngược và bảng dữ liệu.

### Danh Sách Giao Diện Cốt Lõi
Hệ thống cung cấp 5 màn hình nghiệp vụ trọng yếu trải rộng trên 3 phân hệ:
1. **Sơ đồ ghế 2 tầng & Luồng đặt vé (Khách hàng):** Ma trận 40 ghế, đếm ngược giữ chỗ 10 phút, tóm tắt thanh toán VNPay dính cuối màn hình.
2. **Fintech Escrow Dashboard & Quản lý ví (Nhà xe):** 4 thẻ ví (`AVAILABLE`, `HOLDING`, `SETTLING`, `WITHDRAWN`), xác minh KYC ngân hàng, lịch sử giao dịch.
3. **Platform Governance & Đối Soát VNPay (Ban Quản Trị):** Cảnh báo lệch IPN thời gian thực, chiết khấu hoa hồng 2 cấp, kiểm soát khóa/mở đối tác.
4. **Quản lý Đội xe & Lập lịch trình (Nhà xe):** Bất biến Turnaround Buffer (30 phút an toàn), ngăn kéo tạo và duyệt xung đột lịch trình.
5. **Thẻ lên xe điện tử & Vé kỹ thuật số (Khách hàng):** Mã QR Code mã hóa HMAC-SHA256, tự động cập nhật trạng thái chuyến đi.

---

## 🏛️ Cấu Trúc Mã Nguồn Phân Tách Theo Tính Năng (Feature-Sliced)

```
frontend/src/
├── app/
│   ├── layouts/
│   │   ├── CustomerLayout.vue             # Header sticky 72px, container căn giữa, Footer tối
│   │   ├── OperatorLayout.vue             # Khung Partner Hub (Sidebar Navy 256px / 76px)
│   │   ├── AdminLayout.vue                # Khung điều hành sàn với thanh nút xử lý khẩn cấp
│   │   └── AuthLayout.vue                 # Split-screen 45% Navy / 55% Form
│   └── router/index.js                    # Danh mục định tuyến Vue Router 4
├── modules/
│   ├── auth/                              # Đăng nhập, Đăng ký, Hồ sơ cá nhân, Mã liên kết Telegram
│   ├── catalog-booking/                   # Tìm kiếm, Sơ đồ ghế 2 tầng, Đặt vé VNPay, Vé điện tử
│   ├── map/                               # Bản đồ Việt Nam Leaflet (Esri no-label, mask, buffer 50km, OSRM)
│   ├── partner/                           # Ví ký quỹ, Đội xe & Tài xế, Lập lịch chuyến, Hồ sơ nhà xe
│   └── admin/                             # Chỉ số KPI sàn, Cảnh báo đối soát, Quản lý User & Đơn vé
└── shared/
    ├── api/httpClient.js                  # Axios instance tích hợp Bearer token interceptor
    ├── components/                        # SeatMap2Deck, map/ (LeafletMap, TripRouteMap, StationPickerMap), StatusBadge
    ├── composables/                       # useCountdown, useLayoutWidth
    └── stores/notificationStore.js        # Quản lý thông báo thời gian thực & Telegram Bot
```

---

## 🚀 Các Tính Năng Trọng Yếu Từng Phân Hệ

### 1. Phân Hệ Khách Hàng (`CustomerLayout`)
- **Sơ Đồ Ghế 2 Tầng Tương Tác:** Hiển thị trực quan Tầng 1 (`A01..A20`) và Tầng 2 (`B01..B20`), 5 màu sắc trạng thái ghế chuẩn mực, giá vé căn chỉnh hoàn hảo.
- **Bản Đồ Tuyến Đường Việt Nam (`TripRouteMap` + OSRM):** Tích hợp Leaflet dùng basemap Esri `World_Light_Gray_Base` (không nhãn), lớp mask che đất liền nước ngoài, buffer hàng hải 50 km (AEQD), nhãn tiếng Việt độc lập `QUẦN ĐẢO HOÀNG SA` & `QUẦN ĐẢO TRƯỜNG SA`, và định tuyến đường bộ OSRM.
- **Đếm Ngược Giữ Chỗ 10 Phút:** Bộ đếm thời gian thực `useCountdown.js` tự động cảnh báo màu hổ phách khi còn dưới 2 phút và điều hướng an toàn khi hết hạn.
- **Thẻ Lên Xe Kỹ Thuật Số (E-Ticket):** Giao diện vé điện tử phân tách đường răng cưa chuẩn hàng không, tích hợp mã QR mã hóa `HMAC-SHA256` chống làm giả vé.

### 2. Không Gian Nhà Xe Đối Tác (`OperatorLayout`)
- **Quản Trị Ví Ký Quỹ 4 Số Dư:** Theo dõi minh bạch `AVAILABLE`, `HOLDING_ESCROW`, `SETTLING`, và `WITHDRAWN`.
- **Hồ Sơ Đội Xe & Tài Xế:** Sử dụng Slide-over Drawer (520px) nhập liệu tốc độ cao và upload giấy tờ phương tiện qua Firebase Storage.
- **Kiểm Soát Turnaround Buffer 30 Phút:** Tự động phát hiện và cảnh báo xung đột lịch trình phương tiện / tài xế dưới 30 phút giữa các chuyến.

### 3. Trung Tâm Điều Hành Quản Trị Viên (`AdminLayout`)
- **Chọn Tọa Độ Bến Xe (`StationPickerMap`):** Bản đồ Leaflet tương tác hỗ trợ Admin chọn chính xác tọa độ lat/lng khi tạo hoặc cập nhật bến xe (`AdminStationsView`).
- **Cảnh Báo Lệch Đối Soát IPN VNPay:** Hiển thị nổi bật các giao dịch bất thường giữa cổng thanh toán và hệ thống sàn để xử lý khẩn cấp.
- **Cấu Hình Hoa Hồng 2 Cấp:** Tùy biến tỷ lệ chiết khấu sàn toàn hệ thống và ghi đè riêng cho từng hợp đồng nhà xe (5.0% vs 7.0%).
- **Chốt Chặn `ADMIN_CANNOT_LOCK_SELF`:** Khóa an toàn ngăn chặn Admin tự khóa tài khoản hoặc hạ quyền chính mình.

---

## 🧪 Hệ Thống Kiểm Thử & Đảm Bảo Chất Lượng

### Kiểm Thử Unit & Composables (Vitest)
```bash
npm run test:unit
# Kết quả: 225/225 tests PASS trên 19 test suites
```

### Kiểm Thử End-to-End & Trực Quan Đa Kích Thước Màn Hình (Playwright)
```bash
npm run test:e2e
# Kết quả: 177/177 tests PASS trên Chromium, Mobile (375x667), Tablet (768x1024), Desktop (1440x900)
```

---

## 📦 Đóng Gói Production & Chạy Docker

Frontend được đóng gói qua **Dockerfile đa tầng (Multi-stage)** tạo ra Nginx container siêu nhẹ (< 25MB):
- **Stage 1 (Builder):** Node 22 Alpine chạy `npm ci && npm run build` (hoàn tất trong ~2.5 giây).
- **Stage 2 (Runtime):** Nginx 1.27 Alpine với nén Gzip, điều hướng SPA fallback và Reverse Proxy chuyển tiếp `/api/` về Backend.

```bash
# Biên dịch mã nguồn production
npm run build

# Khởi chạy preview server cục bộ
npm run preview -- --port 4173
```
