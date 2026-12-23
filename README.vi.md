# 🎫 VeloBus — Nền Tảng Đặt Vé Xe Khách & Điều Phối Đội Xe Hiệu Năng Cao

<p align="center">
  🌐 <b><a href="README.md">English</a></b> | <b><a href="README.vi.md">Tiếng Việt</a></b>
</p>

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.16-6DB33F?style=for-the-badge&logo=spring-boot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Vue 3](https://img.shields.io/badge/Vue-3.5.47-4FC08D?style=for-the-badge&logo=vuedotjs&logoColor=white)](https://vuejs.org/)
[![Shadcn Vue](https://img.shields.io/badge/Shadcn_Vue-Reka_UI-000000?style=for-the-badge&logo=radixui&logoColor=white)](https://www.shadcn-vue.com/)
[![Tailwind CSS](https://img.shields.io/badge/TailwindCSS-3.4.17-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)](https://tailwindcss.com/)
[![MySQL](https://img.shields.io/badge/MySQL-8.4%20LTS-4479A1?style=for-the-badge&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![Redis](https://img.shields.io/badge/Redis-7.2-DC382D?style=for-the-badge&logo=redis&logoColor=white)](https://redis.io/)
[![Leaflet](https://img.shields.io/badge/Leaflet-1.9.4-199900?style=for-the-badge&logo=leaflet&logoColor=white)](https://leafletjs.com/)
[![OSRM](https://img.shields.io/badge/OSRM-Self--Hosted_Routing-0F766E?style=for-the-badge)](infrastructure/osrm/docker-compose.yml)
[![CI Pipeline](https://img.shields.io/badge/CI%2FCD-GitHub_Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)](.github/workflows/ci.yml)
[![Tests](https://img.shields.io/badge/Tests-720%2B%20Passed-success?style=for-the-badge&logo=junit5&logoColor=white)]()

Nền tảng thương mại điện tử phân phối vé xe khách liên tỉnh, điều phối đội xe và quyết toán ký quỹ (Fintech Escrow) đa đối tác cấp doanh nghiệp. Hệ thống được kiến trúc theo chuẩn mực **Kiến trúc Lục giác (Hexagonal / Clean Architecture)**, **Thiết kế hướng miền (DDD)**, và mô hình **Modular Monolith** hiện đại.

Lấy cảm hứng từ các nền tảng hàng đầu thực tế như **Vexere** và **Shopee**, VeloBus giải quyết dứt điểm các bài toán hóc búa của hệ thống phân tán: **truy xuất danh mục dưới 20ms nhờ Redis Cache, cam kết tuyệt đối không bán trùng ghế (Zero Overbooking) qua Redisson kết hợp ràng buộc Database, cổng thanh toán VNPay xử lý lặp (Idempotent), tự động hóa quyết toán ví ký quỹ nhà xe và giao diện đa phân hệ chuẩn mực theo hệ thống thiết kế Claude+ Warm Minimalist Enterprise Mobility**.

---

## 📑 Tài Liệu Kiến Trúc Chuyên Sâu

Vui lòng tham khảo tài liệu chuyên biệt của từng phân hệ:
- ⚙️ **[Tài Liệu Kỹ Thuật Backend](backend/README.vi.md) ([English](backend/README.md)):** Thiết kế DDD, 6 Bounded Contexts (+ Shared Kernel & Bootstrap), 33 Maven Modules, Khóa phân tán Redisson, Virtual Threads Java 21, và FSM.
- 🖥️ **[Tài Liệu Kỹ Thuật Frontend](frontend/README.vi.md) ([English](frontend/README.md)):** Vue 3.5, TypeScript, Reka UI, Shadcn Vue, Tailwind CSS, hệ thống thiết kế Claude+ Warm Minimalist Enterprise Mobility, 3 Portals, và kiểm thử Playwright E2E.
- 🛠️ **[Sổ Tay Vận Hành & Staging Runbook](docs/RUNBOOK.md):** Triển khai Production, xoay vòng secrets, xử lý sự cố DB/Redis/Escrow, và quy trình kiểm thử VNPay IPN live trên Staging.

---

## 🏛️ Cấu Trúc Monorepo Toàn Sàn

```
velobus-ticketing-platform/
├── backend/                               # Lõi phân tán Spring Boot 3.5.16 + Java 21
│   ├── shared-kernel/                     # Value Objects, Ngoại lệ lõi, Kiểu dữ liệu chung
│   ├── context-identity/                  # Xác thực, JWT, Phân quyền RBAC, Quản trị người dùng
│   ├── context-catalog/                   # Bến xe, Tuyến đường, Chuyến đi, Tầng Cache Redis
│   ├── context-booking/                   # Khóa phân tán Redisson, FSM Vòng đời đơn vé
│   ├── context-payment/                   # Cổng thanh toán VNPay HMAC-SHA512, Idempotent IPN
│   ├── context-notification/              # Thông báo đẩy FCM, Telegram Bot, Firebase Storage
│   ├── context-partner/                   # Nhà xe đối tác, Quản lý đội xe & tài xế, Ví ký quỹ
│   └── ticket-start/                      # Điểm khởi động và đóng gói toàn bộ Monolith
│
├── frontend/                              # Giao diện người dùng Vue 3 + TypeScript + Reka UI + Shadcn Vue + Tailwind CSS
│   ├── src/app/                           # Khung giao diện (Khách, Nhà xe, Admin, Auth) & Router
│   ├── src/modules/auth/                  # Đăng nhập, Đăng ký, Hồ sơ cá nhân & Mã OTP Telegram
│   ├── src/modules/catalog-booking/       # Tra cứu, Sơ đồ ghế 2 tầng, Thanh toán VNPay, Vé điện tử
│   ├── src/modules/map/                   # Bản đồ Việt Nam Leaflet, GeoJSON Mask/Buffer & OSRM Adapter
│   ├── src/modules/partner/               # Ví ký quỹ, Quản lý đội xe, Lập lịch trình chuyến
│   ├── src/modules/admin/                 # Chỉ số KPI sàn, Cảnh báo đối soát, Backoffice
│   └── src/shared/                        # HTTP Client, Design System Kit, Map Components, Composables
│
├── infrastructure/osrm/                   # Hạ tầng định tuyến đường bộ OSRM tự host (cổng 5000)
├── environment/                           # Script khởi tạo Database, stress test K6, seed data
├── scripts/                               # Bộ script tự động hóa Hybrid Dev, quản lý PID & smoke-test
├── docs/                                  # Toàn bộ tài liệu đặc tả kiến trúc & hướng dẫn thiết kế
├── Makefile                               # Điểm vào CLI thống nhất (Dev, Docker, OSRM)
├── docker-compose.dev.yml                 # Hạ tầng Hybrid Dev (MySQL & Redis bind 127.0.0.1)
├── docker-compose.yml                     # Điều phối Full Docker Integration (4 containers)
├── docker-compose.prod.yml                # Đóng gói và triển khai Production
└── .github/workflows/ci.yml               # Đường ống CI/CD tự động & Quét mã độc hại
```

---

## 🎨 Hệ Thống Thiết Kế UI/UX — Claude+ Warm Minimalist Enterprise Mobility

VeloBus áp dụng hệ thống thiết kế **Claude+ Warm Minimalist Enterprise Mobility**, tối ưu cho vận hành vận tải mật độ dữ liệu cao và minh bạch ví ký quỹ Fintech:
- **Design Tokens:** Bảng màu Warm Minimalist (tương phản động chuẩn WCAG 2.1 AA &ge; 4.5:1), tùy biến theme runtime và hỗ trợ Light/Dark mode bền vững.
- **Component Primitives:** Kiến trúc headless Reka UI & Shadcn Vue, TanStack Vue Table v9, Lucide Icons và hệ thống thông báo Sonner.
- **Typography:** Kết hợp `Be Vietnam Pro` / `Outfit` (Hiển thị & Tiêu đề) và `Geist Mono` (Số liệu & Mốc thời gian) với chuẩn `tabular-nums` chống nhảy layout theo thời gian thực.

| Mã Giao Diện | Vai Trò & Tên Giao Diện | Điểm Nhấn Kỹ Thuật Nghiệp Vụ |
| :--- | :--- | :--- |
| `seat-map` | **Khách hàng: Sơ đồ ghế 2 tầng** | Ma trận 40 ghế, đếm ngược giữ chỗ 10:00, tóm tắt đơn vé VNPay. |
| `operator-escrow` | **Chủ xe: Fintech Escrow Dashboard** | 4 số dư (`AVAILABLE`, `PENDING`, `LOCKED`, `DEBT`), sổ cái bất biến, cô lập ngữ cảnh ngân hàng. |
| `admin-reconciliation` | **Admin: Governance & Đối Soát VNPay** | Cảnh báo IPN lệch đối soát thời gian thực, chiết khấu 2 cấp, Audit Trail. |
| `operator-fleet` | **Chủ xe: Đội xe & Lập lịch** | Bất biến Turnaround Buffer (30 phút), ngăn kéo tạo chuyến thông minh. |
| `digital-ticket` | **Khách hàng: Thẻ lên xe điện tử** | Vé điện tử chuẩn hàng không, mã QR bảo mật mã hóa HMAC-SHA256. |

---

## 🔒 Các Bất Biến Nghiệp Vụ & Kỹ Thuật Trọng Yếu

1. **Cam Kết Zero Overbooking (Phòng thủ 2 lớp):**
   - Khóa phân tán: Redis Owner-Token Lease Lock (`SETNX` + TTL + Lua CAS) trên khóa `lock:trip:{tripId}:seat:{seatNumber}`.
   - Ràng buộc tầng CSDL: Bảng `seats` của MySQL thiết lập Unique Key `uq_trip_seat (trip_id, seat_number)` kết hợp khóa bi quan InnoDB (`SELECT ... FOR UPDATE`) trên bản ghi ghế vật lý.
2. **Khoảng Đệm Vận Hành (Turnaround Buffer 30 Phút):**
   - Bắt buộc duy trì khoảng cách tối thiểu 30 phút giữa hai chuyến xe kế tiếp của cùng một xe hoặc một tài xế nhằm chống trùng lịch và bảo dưỡng phương tiện.
3. **Bảo Mật Fail-Closed & Cô Lập Dữ Liệu Nhà Xe (Tenant Isolation):**
   - Mọi thao tác của nhà xe bắt buộc sử dụng `findByIdAndOperatorId(id, operator.getId())`, triệt tiêu lỗ hổng IDOR.
   - Các hành động quản trị viên và nhà xe phân giải danh tính nghiêm ngặt qua `IdentityPort` từ `Principal`, tuyệt đối không dùng fallback ngầm định; phiên Bearer JWT được bảo vệ kèm chính sách CSP/XSS nghiêm ngặt.
4. **Quyết Toán Ký Quỹ Đảm Bảo Idempotency:**
   - Webhook IPN từ VNPay kiểm tra tính toàn vẹn chữ ký (HMAC-SHA512), số tiền thanh toán và chuyển trạng thái FSM an toàn ngay cả khi webhook bị gọi lặp lại.
   - Luồng tạo lệnh rút tiền nhà xe áp dụng `Idempotency-Key` (ràng buộc unique `withdrawal_requests.idempotency_key`) dưới khóa bi quan trên ví; `OperatorWallet` ném ngoại lệ ngay khi vi phạm bất biến `lockedBalance` (không âm thầm clamp).

---

## 🧪 Hệ Thống Kiểm Thử Tự Động (720+ Tests)

Repository đảm bảo chất lượng với **hơn 720 bài kiểm thử tự động đa tầng**:

```
========================================================================================
Sổ Cái Đo Lường Chất Lượng Tự Động VeloBus — Mainline Baseline Hiện Tại
========================================================================================
Lớp 1: Kiểm Thử Backend Monorepo (JUnit 5 / Real MySQL 8.4 / Redis 7.2 / Spring Boot 3.5.16)
  - Số Lượng Maven Reactor Modules:    33 Modules (100% BUILD SUCCESS)
  - Kiểm Thử Unit & Controller (mvn test): 322 Passed, 0 Failed, 0 Skipped
  - Module ticket-start (Unit Suites): 54 Passed, 0 Failed, 0 Skipped
  - Các Suite Tích Hợp Hạ Tầng Thật (Real MySQL 8.4 & Redis 7.2):
      • RealMySqlConcurrencyAndTransactionIT:   6 Passed, 0 Skipped
      • RealMySqlWithdrawalConcurrencyIT:      5 Passed, 0 Skipped (xử lý deadlock InnoDB 1213)
      • RealRedisAndMySqlIdempotencyIT:       14 Passed, 0 Skipped
      • GateB53CapabilityIT:                   7 Passed, 0 Skipped
      • Tổng Kiểm Thử Tích Hợp:               32 Passed, 0 Skipped (100% XANH)

Lớp 2: Kiểm Thử Đơn Vị & Tĩnh Frontend (Vue 3.5 / TypeScript / Vitest / Happy-DOM)
  - Số Lượng Test Suites:              19 Passed / 19 Suites (100% XANH)
  - Tổng Số Bài Kiểm Thử Đơn Vị:       227 Passed, 0 Failed, 0 Skipped
  - Kiểm Tra Kiểu (vue-tsc --noEmit):  0 Lỗi (Strict TypeScript)
  - Linter AST Design System:          0 Vi Phạm trên toàn bộ 24 màn hình đã chuyển đổi
  - Đóng Gói Production (vite build):  THÀNH CÔNG (Bundle index 167.37 kB, gzipped 56.59 kB)

Lớp 3: Fullstack E2E Thật (Playwright kiểm thử trực tiếp Spring Boot, MySQL & Redis)
  - Hành Trình Khách Hàng:             1 Passed / 1 Test (9 bước xác thực toàn diện)
  - Luồng Xác Minh: Fixed-expiry token sync, chặn quyền RBAC, giữ chỗ DB thật, redirect VNPay

Lớp 4: Playwright E2E Mocked (Hợp đồng API & Hồi quy biên)
  - Tổng Số Ca Đã Chạy:               177 Ca
  - Số Ca Đạt Chuẩn:                  177 Passed
  - Tồn Đọng Lỗi:                     0 Failed
  - Bỏ Qua (Skipped):                 0 Skipped

Lớp 5: Kiểm Toán Bảo Mật & Chuỗi Cung Ứng (scripts/run-security-scans.sh)
  - OSV-Scanner (259 Maven + 311 NPM): 0 lỗ hổng chưa xử lý
  - TruffleHog Git History Scan:       0 secret bị rò rỉ
========================================================================================
```

```bash
# Biên dịch sạch và kiểm thử hồi quy Backend
mvn clean verify -B -f backend/pom.xml

# Kiểm tra tĩnh và chạy kiểm thử Unit Frontend
cd frontend && npm ci
cd frontend && npm run type-check
cd frontend && npm run test:unit
cd frontend && node scripts/lint-design-system.js
cd frontend && npm run build

# Chạy Fullstack E2E trực tiếp trên Backend (8080), MySQL (3307), Redis (6379), Preview (4173)
cd frontend && npm run test:e2e:fullstack
```

---

## ⚡ Môi Trường Phát Triển Lai — Hybrid Development Environment (Khuyên Dùng Hằng Ngày)

Để tối ưu tốc độ phản hồi khi phát triển trên **WSL2 Ubuntu** mà không cần rebuild Docker image mỗi lần sửa code, VeloBus triển khai kiến trúc **Hybrid Development Environment**:
- **Hạ tầng trong Docker (`docker-compose.dev.yml`):** Chỉ chạy `ticket-mysql` (`127.0.0.1:3307`) và `ticket-redis` (`127.0.0.1:6379`) với named volumes bền vững (`mysql_dev_data`, `redis_dev_data`).
- **Frontend Chạy Local:** Vite Dev Server (`http://127.0.0.1:5173`) hỗ trợ HMR tức thì cho Vue 3 + Tailwind CSS và reverse proxy `/api` sang `http://127.0.0.1:8080`.
- **Backend Chạy Local:** Java 21 + Spring Boot (`http://127.0.0.1:8080`, profile `dev`) tích hợp **Spring Boot DevTools** + **Multi-Module Reactor Workspace Classpath** (`*/target/classes` của toàn bộ 26 modules) + **Automatic Incremental Compiler Watcher** (`mvn compile -pl <changed-module> -am -T 1C`). Khi sửa code ở bất kỳ module nào, hệ thống tự động biên dịch incremental (`~1s`) và restart Spring context (`~2.6s`).

### 1. Kiểm Tra Công Cụ & Khởi Tạo Lần Đầu
```bash
# Kiểm tra JDK 21, Maven, Node 22+, Docker Compose V2 và vị trí filesystem WSL2
make doctor

# Khởi tạo .env từ .env.example, cài đặt npm dependencies và biên dịch Maven reactor
make setup
```

### 2. Khởi Động Hằng Ngày & Kiểm Chứng Auto-Reload
```bash
# Khởi động MySQL & Redis (Docker) + Backend (Local DevTools + Auto-Compiler) + Frontend (Vite HMR)
make dev
```
- **Chạy từng phần hoặc kết hợp với IDE (IntelliJ / VS Code):**
  - `make infra` — Bật MySQL (`127.0.0.1:3307`), Redis (`127.0.0.1:6379`) và OSRM (`127.0.0.1:5000` nếu đã prepare).
  - `make backend` — Chạy Backend local kèm trình theo dõi tự động biên dịch multi-module (hoặc chạy/debug `com.ticket.TicketApplication` trực tiếp trong IDE; `make dev` tự động phát hiện và tái sử dụng tiến trình Backend do IDE quản lý trên cổng `8080`, hoặc bật `DEBUG=true make backend` để mở cổng debug JDWP `127.0.0.1:5005`).
  - `make frontend` — Chạy Vite Dev Server local (`127.0.0.1:5173`).
- **Cách kiểm tra Auto-Reload:**
  - Sửa file `.vue` / `.js` / Tailwind trong `frontend/src/` $\to$ Vite HMR cập nhật giao diện ngay lập tức.
  - Sửa file `.java` / `.yml` trong `ticket-start` hoặc bất kỳ module phụ thuộc nào (`context-catalog`, `context-booking`, v.v.) $\to$ watcher tự động biên dịch module thay đổi và DevTools tự động khởi động lại ngữ cảnh Spring trong ~2–3 giây.
- **Dừng Hệ Thống An Toàn:**
  - `make stop` — Dừng các tiến trình local theo đúng PID đã xác thực (không ảnh hưởng các tiến trình Java/Node khác trên máy và giữ nguyên dữ liệu DB).
  - `make infra-stop` — Dừng container `ticket-mysql`, `ticket-redis` và `velobus-osrm` (bảo toàn volumes).

### 3. Bảng Tham Chiếu Lệnh Makefile (20 Commands)

| Câu Lệnh | Chức Năng |
| :--- | :--- |
| `make help` | Hiển thị danh sách toàn bộ câu lệnh hỗ trợ |
| `make doctor` | Kiểm tra prerequisites (JDK 21, Maven, Node, Docker Compose V2, WSL2 filesystem) |
| `make setup` | Khởi tạo `.env`, cài đặt dependencies frontend và biên dịch backend |
| `make infra` | Khởi động MySQL, Redis và OSRM (nếu đã prepare) trong Docker và chờ healthcheck |
| `make infra-stop` | Dừng MySQL, Redis và OSRM containers (bảo toàn volumes) |
| `make infra-status` | Kiểm tra trạng thái các container hạ tầng và OSRM |
| `make osrm-prepare` | Tải và tiền xử lý dữ liệu OSM Việt Nam cho OSRM local (`infrastructure/osrm/`) |
| `make osrm-up` | Khởi động riêng container OSRM local trên cổng `5000` |
| `make osrm-stop` | Dừng container OSRM local |
| `make dev` | Khởi động trọn bộ Hybrid Development Environment (Infra + Backend + Vite HMR) |
| `make backend` | Khởi động Backend Spring Boot local + Multi-module Auto-Compile Watcher |
| `make frontend` | Khởi động Frontend Vite Dev Server local (HMR) |
| `make stop` | Dừng các tiến trình ứng dụng local an toàn theo PID |
| `make logs` | Xem log trực tiếp của MySQL và Redis containers |
| `make smoke-test` | Kiểm thử khói tự động (Infra + Actuator Health + Catalog API + Vite/Nginx Proxy) |
| `make test` | Chạy toàn bộ unit & integration tests của Backend và Frontend |
| `make test-backend` | Chạy bộ test Maven của Backend |
| `make test-frontend` | Chạy bộ test Vitest của Frontend |
| `make build` | Build Docker images cho Backend và Frontend |
| `make integration` | Khởi động Full Docker Integration Environment gồm 4 containers (`docker-compose.yml`) |
| `make prod` | Khởi động môi trường Production (`docker-compose.prod.yml`) |
| `make clean` | Dọn dẹp thư mục build `target/` và `dist/` an toàn (không xóa DB volumes) |
| `make reset-db` | Xóa và khởi tạo lại DB dev từ `environment/init.sql` (có xác nhận `[y/N]`) |

---

## 🚀 Chạy Tích Hợp Full Docker & Triển Khai Production

Khi cần kiểm thử tích hợp toàn bộ 4 containers trong Docker hoặc kiểm tra bản build Production:

```bash
# Khởi chạy cả 4 containers (MySQL + Redis + Backend JAR + Frontend Nginx)
make integration

# Kiểm tra sức khỏe toàn hệ thống và API proxy
make smoke-test
```

### Các Cổng Dịch Vụ
- **Ứng dụng Web Frontend:** [http://127.0.0.1:5173](http://127.0.0.1:5173) (hoặc `http://localhost:80` ở chế độ Production)
- **Máy chủ Backend REST API:** [http://127.0.0.1:8080](http://127.0.0.1:8080)
- **Tài liệu Swagger / OpenAPI:** [http://127.0.0.1:8080/swagger-ui.html](http://127.0.0.1:8080/swagger-ui.html)
- **Actuator Health Probe:** [http://127.0.0.1:8080/actuator/health](http://127.0.0.1:8080/actuator/health)
- **Cơ sở dữ liệu MySQL:** `127.0.0.1:3307` (`ticket_booking_db`)
- **Bộ đệm Redis Cache:** `127.0.0.1:6379`

### Tài Khoản Seed Mặc Định (Chỉ Dùng Cho Profile `dev`)
- **Super Admin:** `admin` / `admin_dev_password`
- **Nhà xe (Bus Operator):** `operator1` / `operator_dev_password`
- **Khách hàng (Customer):** `customer1` / `customer_dev_password`

### Xử Lý Sự Cố Thường Gặp (Troubleshooting)
- **Trùng cổng `8080` hoặc `5173`:** Nếu trước đó bạn đang chạy container `ticket-backend` hoặc `ticket-frontend` bằng `docker compose up`, lệnh `make infra` và `make dev` sẽ tự động dọn container ứng dụng thừa để giải phóng cổng cho tiến trình local.
- **Cổng MySQL `3307` thay vì `3306`:** Dự án mặc định ánh xạ MySQL ra `127.0.0.1:3307` (`ADR-01`) để tránh xung đột với dịch vụ MySQL cài trên Windows Host khi chạy WSL2.
- **Tốc độ theo dõi file trên WSL2:** Luôn đặt mã nguồn trong phân vùng Linux (`/home/<user>/...`), tránh đặt trong `/mnt/c/...` (lệnh `make doctor` sẽ tự động kiểm tra điều này).

---

## 🏁 Trạng Thái Bản Phát Hành & Quyết Định Nghiệm Thu

```
QUYẾT ĐỊNH: FEATURE COMPLETE — READY FOR RELEASE PULL REQUEST, VERIFICATION PENDING
PHIÊN BẢN PHÁT HÀNH ĐỀ XUẤT: v1.0.0-rc.1
```

- **Đóng băng Tính năng & Bảo toàn Thiết kế:** Toàn bộ 18 màn hình nghiệp vụ đã được chuyển đổi hoàn toàn sang Claude+ Warm Minimalist Enterprise Mobility Design System (Reka UI, Tailwind CSS, TanStack Table). Đã gỡ bỏ 100% các dependency PrimeVue cũ (`package.json`, `main.js` và production bundle).
- **Các Hiệu Chỉnh Hồi Quy Trọng Yếu:**
  - `PartnerCatalogPortAdapter`: Từ chối dứt khoát các giá trị `TripStatus` không hỗ trợ bằng `BusinessException` chuẩn fail-closed (`INVALID_TRIP_STATUS`).
  - `OperatorTripsView`: Loại bỏ fallback từ payload và trạng thái giả mạo; xác thực nghiêm ngặt `PartnerTripResponse` chuẩn và metadata phân trang.
  - Tăng cường Bộ Test Đồng Thời: Bổ sung xử lý Spring `ConcurrencyFailureException` và MySQL InnoDB Deadlock 1213 trong điều kiện tải đồng thời cao. Bổ sung test kiểm chứng rollback transaction.
  - Khẳng Định Không Bỏ Qua Trong CI: Bổ sung assert grep kiểm tra nghiêm ngặt 0 test bị skipped trên cả 4 integration suites cốt lõi.
- **Giới Hạn Tích Hợp Bên Ngoài & Phạm Vi Vận Hành:**
  - **VNPay Sandbox IPN:** Kiểm thử webhook IPN thực tế cần public HTTPS tunnel (như Cloudflare Tunnel hoặc Ngrok) trỏ vào môi trường staging, do URL IPN trên localhost không nhận được webhook từ ngân hàng bên ngoài.
  - **Firebase Storage:** Xác thực tải tệp lên trong CI sử dụng mocked endpoints; cấu hình Google Cloud thực tế được cấp phát trong môi trường triển khai đám mây.
- **Bằng Chứng Thị Giác:** 16 ảnh chụp màn hình đại diện chuẩn xác được lưu trữ và lập mục lục tại [docs/frontend-v2/screenshots-final-release/README.md](docs/frontend-v2/screenshots-final-release/README.md).

---

## 📄 Bản Quyền & Tác Giả

- **Tác giả:** Phan Văn Thành (Kỹ thuật Phần mềm)
- **Repository:** [ahryxx0602/velobus-ticketing-platform](https://github.com/ahryxx0602/velobus-ticketing-platform)
- **Giấy phép:** MIT License — Sẵn sàng cho việc đánh giá kiến trúc, kiểm tra portfolio CV và ứng dụng thực tiễn.
