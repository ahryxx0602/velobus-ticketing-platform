# VeloBus — Tài Liệu Thiết Kế & Kế Hoạch Tích Hợp Bản Đồ Leaflet + Tự Động Hóa Dữ Liệu & Ảnh Thực Tế

> **Phiên bản:** v1.3 (Final Traceability & 3-Round Audit Approved)  
> **Phạm vi:** `context-catalog` (Backend), `ticket-start` (`DatabaseSchemaMigrationConfig`), `frontend` (Customer + Admin + Nginx), `environment/` (Seed Automation + Local Assets)

---

## 0. Mã tài liệu liên quan (Traceability References)

Tham chiếu trực tiếp từ [04.master-traceability-matrix.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/05-architecture-fsm/04.master-traceability-matrix.md):

| Nhóm | Mã tài liệu hiện có trong `docs/` | Mã mới / Mở rộng | Tài liệu gốc |
|---|---|---|---|
| **Business Requirements** | `REQ-CAT-01`, `REQ-CAT-02`, `REQ-CAT-03`, `REQ-PARTNER-01`, `REQ-PARTNER-03`, `REQ-PARTNER-05` | `REQ-MAP-01..04`, `REQ-SEED-01..03` | [03.catalog-and-caching.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/01-business-requirements/03.catalog-and-caching.md) |
| **Domain Aggregates** | `AGG-CATALOG`, `AGG-PARTNER` | — | [03.aggregate-roots.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/02-domain-model/03.aggregate-roots.md) |
| **Database Tables** | `TBL-STATIONS`, `TBL-TRIPS`, `TBL-SEATS`, `TBL-BUS-OPERATORS`, `TBL-BANNERS` | Migration `V8` (`TBL-STATIONS`) | [01.schema-and-erd.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/03-database-design/01.schema-and-erd.md) |
| **Redis Structures** | `REDIS-CACHE-TRIP` (`trip:search:*`, TTL 10m) | Bump prefix `trip:search:v2:` | [03.redis-data-structures.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/03-database-design/03.redis-data-structures.md) |
| **REST APIs** | `API-CAT-01`, `API-CAT-02`, `API-CAT-03`, `API-ADM-CAT-01`, `API-ADM-01`, `API-PARTNER-01`, `API-PARTNER-02`, `API-PARTNER-07`, `API-ADM-PARTNER-01`, `API-ADM-PARTNER-04`, `API-PUB-01` | `API-CAT-04` (`GET /api/v1/catalog/trips/{id}`) | [02.endpoints-specification.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/04-api-and-events/02.endpoints-specification.md) |
| **Frontend Screens** | `FE-SCR-CUST-01`, `FE-SCR-CUST-02`, `FE-SCR-CUST-03` (`SeatSelectionView`), `FE-SCR-OPER-03`, `FE-SCR-OPER-04`, `FE-SCR-ADM-01`, `FE-SCR-ADM-02`, `FE-SCR-ADM-04` | `AdminStationsView` (Quản lý bến & tọa độ) | [03.portals-and-screen-specifications.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/06-frontend-architecture/03.portals-and-screen-specifications.md) |

---

## 1. Mục tiêu & Yêu cầu nghiệp vụ

### 1.1. Tích hợp Bản đồ miễn phí (Leaflet + OpenStreetMap)
- **REQ-MAP-01 (Schema & Tọa độ Bến xe):** Bổ sung cặp tọa độ `latitude` (`DECIMAL(10,7)`) và `longitude` (`DECIMAL(10,7)`) vào bảng `stations` (nullable để tương thích ngược dữ liệu cũ).
- **REQ-MAP-02 (Admin Quản lý & Chọn vị trí trên Bản đồ):** Trên [AdminStationsView.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/admin/views/AdminStationsView.vue), Admin có thể:
  - Xem toàn bộ bến xe có tọa độ trên bản đồ Việt Nam (`StationOverviewMap`).
  - Khi tạo/sửa bến xe, click trực tiếp lên bản đồ Leaflet để điền tự động `latitude`/`longitude` (hoặc nhập tay có validation khoảng hợp lệ `lat ∈ [-90, 90]`, `lng ∈ [-180, 180]`, chuỗi rỗng `""` tự động chuyển về `null`).
- **REQ-MAP-03 (Customer Xem Lộ trình Chuyến xe):** Trên trang chọn ghế / chi tiết chuyến ([SeatSelectionView.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/catalog-booking/views/SeatSelectionView.vue)), hiển thị bản đồ lộ trình **Bến đi → Bến đến** với 2 marker rõ ràng, popup thông tin bến và khoảng cách ước tính (km), hoạt động ổn định cả khi F5 reload trang hoặc mở thẳng URL `/trips/:id/seats` thông qua endpoint `GET /api/v1/catalog/trips/{id}`.
- **REQ-MAP-04 (Chi phí $0 & Ổn định Production):** Sử dụng **Leaflet (`leaflet`)** + **OpenStreetMap (`tile.openstreetmap.org`)**. Mặc định ở production dùng đường nối Geodesic + công thức Haversine (0ms, không phụ thuộc server định tuyến ngoài); OSRM routing (`router.project-osrm.org`) chỉ bật tùy chọn ở dev qua `VITE_ENABLE_OSRM_ROUTING=true` để tránh lỗi rate-limit/timeout của public demo server.

### 1.2. Tự động hóa Dữ liệu Thực tế & Bộ Ảnh Cục Bộ
- **REQ-SEED-01 (Bộ ảnh cục bộ ổn định):** Lưu trữ logo 6 nhà xe và 5 banner quảng cáo thực tế dưới dạng file ảnh tĩnh trong `frontend/public/seed-assets/` (`/seed-assets/logos/*.png`, `/seed-assets/banners/*.png`) để Vite dev và Nginx production phục vụ trực tiếp. *(Đã xác nhận Backend DTO `RegisterOperatorCommand`, `UpdateOperatorProfileCommand`, `BannerCommand` không chặn relative path `/seed-assets/...`.)*
- **REQ-SEED-02 (Single Source of Truth theo thời gian thực):** Giữ [seed-realistic-data.py](file:///home/vanthanh/Ind-Project/Java/ticket-booking/environment/seed-realistic-data.py) làm nguồn dữ liệu duy nhất (Single Source of Truth), nâng cấp dùng `datetime.now()` và bổ sung tọa độ GPS thật cho 20 bến xe Việt Nam.
- **REQ-SEED-03 (Tự động khởi tạo an toàn):** Nếu triển khai auto-seed ở dev (`@Profile("dev")` + `app.seed.realistic.enabled=true`), chỉ thực thi khi DB trống (`stations == 0 && bus_operators == 0`) bằng cách nạp script/SQL dùng chung — **không** nhân bản logic tính toán ví/booking sang Java và **tuyệt đối không** kích hoạt ở `prod`.

---

## 2. Thiết kế kỹ thuật chi tiết

### 2.1. Database & Migration (`DatabaseSchemaMigrationConfig` + `environment/init.sql`)
- Bảng `stations`:
  - `latitude DECIMAL(10,7) NULL`
  - `longitude DECIMAL(10,7) NULL`
- **Migration MySQL 8.4 (Khắc phục HIGH-02):**
  - **Không** dùng cú pháp `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` (không được MySQL 8.4 hỗ trợ).
  - Triển khai version `V8` (`applyV8AddStationCoordinatesIfAbsent(Connection conn)`) trong [DatabaseSchemaMigrationConfig.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/ticket-start/src/main/java/com/ticket/config/DatabaseSchemaMigrationConfig.java), sử dụng helper `columnExists(conn, "stations", "latitude")` / `columnExists(conn, "stations", "longitude")` (truy vấn `information_schema.columns`) dưới sự bảo vệ của `GET_LOCK('velobus_schema_migration', 30)` và ghi log vào `schema_version_history`.
  - Đồng bộ cập nhật bảng `stations` trong [init.sql](file:///home/vanthanh/Ind-Project/Java/ticket-booking/environment/init.sql).
- **Tọa độ GPS thực tế của 20 bến xe Việt Nam:**
  - `BXMDM` (Bến xe Miền Đông Mới, TP.HCM): `10.8794000, 106.8141000`
  - `BXMT` (Bến xe Miền Tây, TP.HCM): `10.7412000, 106.6194000`
  - `BXAS` (Bến xe An Sương, TP.HCM): `10.8439000, 106.6134000`
  - `BXDL` (Bến xe Liên tỉnh Đà Lạt): `11.9267000, 108.4452000`
  - `BXNT` (Bến xe Phía Nam Nha Trang): `12.2388000, 109.1462000`
  - `BXPT` (Bến xe Bắc Phan Thiết): `10.9415000, 108.1058000`
  - `BXVT` (Bến xe Vũng Tàu): `10.3547000, 107.0843000`
  - `BXCT` (Bến xe Trung tâm Cần Thơ): `10.0085000, 105.7524000`
  - `BXCM` (Bến xe Cà Mau): `9.1852000, 105.1665000`
  - `BXDNG` (Bến xe Trung tâm Đà Nẵng): `16.0537000, 108.1714000`
  - `BXHUE` (Bến xe Phía Nam Huế): `16.4472000, 107.6039000`
  - `BXQN` (Bến xe Trung tâm Quy Nhơn): `13.7583000, 109.2089000`
  - `BXBMT` (Bến xe Phía Bắc Buôn Ma Thuột): `12.6951000, 108.0754000`
  - `BXMD` (Bến xe Mỹ Đình, Hà Nội): `21.0285000, 105.7783000`
  - `BXGB` (Bến xe Giáp Bát, Hà Nội): `20.9802000, 105.8414000`
  - `BXNN` (Bến xe Nước Ngầm, Hà Nội): `20.9647000, 105.8421000`
  - `BXSP` (Bến xe Sa Pa): `22.3364000, 103.8438000`
  - `BXHP` (Bến xe Thượng Lý, Hải Phòng): `20.8651000, 106.6473000`
  - `BXHL` (Bến xe Bãi Cháy, Hạ Long): `20.9587000, 107.0241000`
  - `BXVNH` (Bến xe Bắc Vinh): `18.7165000, 105.6673000`

### 2.2. Backend Domain, Application, Cache & Presentation (`context-catalog`)
- **Kiểu dữ liệu chuẩn cho `ddl-auto: validate` (`application-prod.yml`):**
  - [StationJpaEntity.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/context-catalog/catalog-infrastructure/src/main/java/com/ticket/catalog/infrastructure/persistence/entity/StationJpaEntity.java): Dùng `BigDecimal latitude` và `BigDecimal longitude` với `@Column(precision = 10, scale = 7)` để khớp chính xác `DECIMAL(10,7)` khi Hibernate chạy `ddl-auto: validate`.
  - [Station.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/context-catalog/catalog-domain/src/main/java/com/ticket/catalog/domain/model/Station.java) & [StationDto.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/context-catalog/catalog-application/src/main/java/com/ticket/catalog/application/dto/StationDto.java): Bổ sung `BigDecimal latitude`, `BigDecimal longitude` (hoặc `Double` ở DTO/Domain được convert sạch từ `BigDecimal`).
  - [CreateStationCommand.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/context-catalog/catalog-application/src/main/java/com/ticket/catalog/application/dto/CreateStationCommand.java) (dùng chung cho cả `POST /api/v1/admin/stations` và `PUT /api/v1/admin/stations/{id}`): Bổ sung `latitude` (`@DecimalMin("-90.0") @DecimalMax("90.0")`) và `longitude` (`@DecimalMin("-180.0") @DecimalMax("180.0")`) đều optional/nullable.
- **Bổ sung tọa độ vào `TripDto` & Endpoint `GET /api/v1/catalog/trips/{id}` (Khắc phục CRITICAL-01 & CRITICAL-02):**
  - [TripDto.java](file:///home/vanthanh/Ind-Project/Java/ticket-booking/backend/context-catalog/catalog-application/src/main/java/com/ticket/catalog/application/dto/TripDto.java): Thêm `departureLatitude`, `departureLongitude`, `arrivalLatitude`, `arrivalLongitude`.
  - Cập nhật `toTripDto(Trip)` trong cả `SearchTripsUseCaseImpl` và `AdminCatalogServiceImpl` để map đủ 4 field tọa độ từ `departureStation` & `arrivalStation`.
  - **Cập nhật 5 điểm mapping thủ công (Khắc phục HIGH-04 & Vòng 3):**
    1. `StationRepositoryImpl.save(Station)` (`entity.setLatitude/Longitude(...)`)
    2. `StationRepositoryImpl.toDomain(StationJpaEntity)`
    3. `AdminCatalogServiceImpl.toStationDto(Station)` (và gán từ `CreateStationCommand` trong `execute`/`updateStation`)
    4. `SearchTripsUseCaseImpl.toStationDto(Station)` (phục vụ `API-CAT-03`: `GET /api/v1/catalog/stations`)
    5. **`TripRepositoryImpl.toDomain(TripJpaEntity)`:** Bổ sung map `latitude`/`longitude` khi dựng `Station.builder()` cho `departureStation` & `arrivalStation` (đã có `JOIN FETCH` trong `SpringDataTripRepository`).
  - **Bổ sung endpoint `API-CAT-04` (`GET /api/v1/catalog/trips/{id}`):** Thêm `GetTripByIdUseCase` (hoặc method trong `SearchTripsUseCaseImpl`) và route trong `TripCatalogController` trả về `TripDto` (đã gồm tọa độ bến đi/đến) cho phép public (`SecurityConfig` đã `permitAll()` cho `/api/v1/catalog/**`):
    - Ném `EntityNotFoundException("Trip", tripId)` (HTTP `404`) nếu không tồn tại.
    - Trả về bình thường kể cả khi `status == CANCELLED` để `SeatSelectionView.vue` hiển thị tuyến + bản đồ và khóa nút đặt vé.
    - Không cache key chi tiết để tránh stale `status`.
- **Redis Cache Safety (Khắc phục HIGH-01):**
  - Danh sách `stations` hiện không cache trong Redis.
  - `TripRedisCacheService` đang cache `List<TripDto>` dưới prefix `"trip:search:"` (TTL 10 phút). Khi thêm 4 field mới vào `TripDto`, đổi `CACHE_PREFIX` thành `"trip:search:v2:"` để không phục vụ JSON thiếu tọa độ từ cache cũ, đồng thời bổ sung `triggerPostCommitCacheEviction()` cho `AdminCatalogServiceImpl.execute(CreateStationCommand)` tương tự `updateStation`/`deleteStation`.

### 2.3. Frontend Architecture (`frontend/`)
- **Thư viện:** `leaflet` + `@types/leaflet`.
- **Types (`frontend/src/types/booking.ts`):**
  - Cập nhật `StationDto` thêm `latitude?: number | null`, `longitude?: number | null`.
  - Cập nhật `TripSummaryDto` thêm `departureLatitude?: number | null`, `departureLongitude?: number | null`, `arrivalLatitude?: number | null`, `arrivalLongitude?: number | null`.
- **Reusable Components trong `frontend/src/shared/components/map/`:**
  1. `LeafletMap.vue`:
     - Quản lý lifecycle (`onMounted` khởi tạo `L.map`, `onBeforeUnmount` gọi `map.remove()`).
     - Guard `typeof ResizeObserver !== 'undefined'` (tương thích Vitest `happy-dom`) để tự động gọi `map.invalidateSize()` khi map nằm trong Modal/Tab.
     - **Stacking Context & Mobile (`375px`) (Vòng 3):** Bọc container ngoài cùng của `LeafletMap.vue` bằng `relative isolate z-0 overflow-hidden` (ngăn Leaflet `.leaflet-pane` `z-index: 400` / `.leaflet-top` `z-index: 1000` đè lên sticky header `z-30`, mobile booking bar `z-30`, hay Modal/Drawer `z-50`), và đặt chiều cao cố định responsive (ví dụ `h-56 sm:h-64` ở `TripRouteMap.vue`).
     - Dùng `L.divIcon` SVG theo design token của VeloBus để tránh lỗi `404 marker-icon.png` khi Vite bundle production.
     - Dark mode: hỗ trợ class CSS filter dịu mắt cho tile OpenStreetMap khi `<html class="dark">` đang bật.
  2. `TripRouteMap.vue`:
     - Tích hợp vào [SeatSelectionView.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/catalog-booking/views/SeatSelectionView.vue).
     - Nếu `history.state?.trip` thiếu metadata hoặc tọa độ (do F5 reload hoặc mở thẳng link `/trips/:id/seats`), gọi `GET /api/v1/catalog/trips/${tripId}` (`catalogBookingApi.getTripDetail(tripId)`) để nạp đầy đủ thông tin tuyến + tọa độ.
     - Mặc định vẽ đường nối Geodesic + hiển thị khoảng cách Haversine (km). Chỉ gọi OSRM khi `import.meta.env.VITE_ENABLE_OSRM_ROUTING === 'true'` (timeout 2.5s, lỗi tự fallback về Geodesic).
     - Nếu thiếu tọa độ bến -> hiển thị empty/fallback card gọn gàng, không lỗi JS.
  3. `StationPickerMap.vue`:
     - Tích hợp vào [AdminStationsView.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/admin/views/AdminStationsView.vue):
       - Chế độ Overview: hiển thị tất cả bến xe có tọa độ trên bản đồ Việt Nam, click marker lọc/highlight bến tương ứng.
       - Chế độ Picker trong form Create/Edit: click bản đồ cập nhật `latitude`, `longitude`.
       - **Lưu ý mapping field (MEDIUM-04):** Form state `newStation` đang dùng `id` cho `code` và `province` cho `city` (giữ nguyên payload API `{ code, name, city, latitude, longitude }`, chuẩn hóa `"" -> null` trước khi gửi API); nhớ cập nhật đủ `latitude`, `longitude` vào `fetchStations()`, `newStation`, `startEditStation()`, `cancelEditStation()`.
- **Nginx Configuration ([nginx.conf](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/nginx.conf)) (Khắc phục HIGH-03 & MEDIUM-03):**
  - Thêm block `location /seed-assets/` với `expires 30d; add_header Cache-Control "public";` và **lặp lại đầy đủ các Security Headers** (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, `Content-Security-Policy`) giống `location /assets/`.
  - Giữ `connect-src` chặt chẽ (không cần mở `router.project-osrm.org` ở production vì OSRM mặc định tắt ở prod).

### 2.4. Tự động hóa Seed & Bộ Ảnh Thực tế
- **Ảnh cục bộ trong `frontend/public/seed-assets/`:**
  - `logos/`: `futa.png`, `thanhbuoi.png`, `kumho.png`, `hoanglong.png`, `saoviet.png`, `minhquoc.png`.
  - `banners/`: `tet-dalat.png`, `futa-vungtau.png`, `thanhbuoi-cabin.png`, `saoviet-sapa.png`, `kumho-phanthiet.png`.
- **Nâng cấp `environment/seed-realistic-data.py`:**
  - Đổi `BASE_NOW = datetime.now().replace(second=0, microsecond=0)`.
  - Gán tọa độ GPS thật cho 20 bến xe, `/seed-assets/logos/...` cho 6 nhà xe, và `/seed-assets/banners/...` cho 5 banner.
- **Auto-seed an toàn ở dev:**
  - Script 1 lệnh (hoặc `CommandLineRunner` ở `@Profile("dev")` + `app.seed.realistic.enabled=true` đọc file SQL/JSON dùng chung từ `environment/` khi `stations == 0 && bus_operators == 0`).

---

## 3. Kế hoạch triển khai theo từng Phase

| Phase | Nội dung chính | File / Thành phần tác động | Tiêu chí nghiệm thu |
|---|---|---|---|
| **Phase M1** | Schema `stations` (`V8` trong `DatabaseSchemaMigrationConfig`) + `Station`, `TripDto`, `CreateStationCommand`, `API-CAT-04` (`GET /catalog/trips/{id}`) + 5 mappers (gồm `TripRepositoryImpl.toDomain`) + `TripRedisCacheService` (`v2`) | `DatabaseSchemaMigrationConfig.java`, `init.sql`, `Station*.java`, `TripDto.java`, `TripRepositoryImpl.java`, `TripCatalogController.java`, `SearchTripsUseCaseImpl.java`, `AdminCatalogServiceImpl.java`, `TripRedisCacheService.java` | Backend compile & `mvn test` pass; `ddl-auto=validate` pass trên MySQL 8.4; `API-CAT-03`, `API-CAT-01`, `API-CAT-04` trả đủ tọa độ |
| **Phase M2** | Sinh bộ ảnh thực tế `frontend/public/seed-assets/` + Cập nhật `seed-realistic-data.py` (`NOW()` + GPS + ảnh cục bộ) + nạp lại DB | `frontend/public/seed-assets/**`, `environment/seed-realistic-data.py`, `environment/seed-realistic-data.sql` | 11 ảnh load HTTP 200 qua `/seed-assets/...`; 20 bến xe có tọa độ; `operator1`, `customer1`, `customer2`, `admin1` đồng bộ |
| **Phase M3** | Cài `leaflet` + Component `LeafletMap.vue`, `TripRouteMap.vue`, `StationPickerMap.vue` + Tích hợp `SeatSelectionView`, `AdminStationsView`, `nginx.conf` | `package.json`, `nginx.conf`, `types/booking.ts`, `shared/components/map/*`, `AdminStationsView.vue`, `SeatSelectionView.vue` | Map render đúng cả Light/Dark mode & khi F5 reload `SeatSelectionView`; Vitest (mock `leaflet`) pass |
| **Phase M4** | Kiểm thử toàn diện (JUnit, Vitest, Docker production build & smoke test) | `vitest`, `mvn test`, `docker compose` | 0 lỗi console, 0 lỗi CSP, build Nginx production phục vụ `/seed-assets/` và map thành công |

---

## 4. Nhật ký Review & Cải thiện (v1.0 → v1.1)

| ID | Mức độ | Phát hiện từ Review đối chiếu Codebase | Cách đã cải thiện trong v1.1 |
|---|---|---|---|
| **CRITICAL-01** | Critical | `TripDto` chưa có tọa độ bến đi/đến và `SeatSelectionView.vue` mất metadata khi F5 reload (`history.state?.trip`). | Bổ sung `departureLatitude/Longitude`, `arrivalLatitude/Longitude` vào `TripDto` và thêm cơ chế fallback gọi `getStations()` tại `SeatSelectionView.vue`. |
| **HIGH-01** | High | `TripRedisCacheService` cache `List<TripDto>` 10 phút dưới prefix `"trip:search:"`; `CreateStation` chưa evict cache. | Đổi `CACHE_PREFIX` thành `"trip:search:v2:"` và bổ sung `triggerPostCommitCacheEviction()` khi tạo mới bến xe. |
| **HIGH-02** | High | MySQL 8.4 không hỗ trợ `ADD COLUMN IF NOT EXISTS`; `application-prod.yml` bật `ddl-auto: validate`. | Dùng `DatabaseSchemaMigrationConfig` (`applyV8AddStationCoordinatesIfAbsent` + `columnExists`) và `BigDecimal(10,7)` trên `StationJpaEntity`. |
| **HIGH-03** | High | Public OSRM server (`router.project-osrm.org`) có rate-limit, dễ timeout ở production. | Tắt OSRM mặc định ở prod (`VITE_ENABLE_OSRM_ROUTING=false`), mặc định dùng Geodesic + Haversine tức thì. |
| **MEDIUM-01** | Medium | Viết lại seeder trong Java sẽ trùng lặp 819 dòng với `seed-realistic-data.py`. | Giữ `seed-realistic-data.py` (dùng `datetime.now()`) làm Single Source of Truth. |
| **MEDIUM-02** | Medium | `PUT /admin/stations/{id}` dùng chung `CreateStationCommand`; chuỗi `""` từ form có thể làm lỗi Jackson parse số. | Chuẩn hóa `"" -> null` ở `AdminStationsView.vue` trước khi gửi API. |
| **MEDIUM-03** | Medium | `happy-dom` trong Vitest thiếu layout/ResizeObserver thực; `nginx.conf` cần cache + lặp lại security headers cho `/seed-assets/`. | Guard `ResizeObserver` trong `LeafletMap.vue`, mock `leaflet` trong Vitest, và thêm `location /seed-assets/` kèm đủ security headers trong `nginx.conf`. |
| **CRITICAL-02 (Vòng 2)** | Critical | `TripCatalogController` chưa có `GET /api/v1/catalog/trips/{id}`, nên F5 reload ở `SeatSelectionView.vue` không biết `departureStationCode` để tra `getStations()`. | Bổ sung endpoint `GET /api/v1/catalog/trips/{id}` trả `TripDto` kèm tọa độ và gọi ở `SeatSelectionView.vue` khi thiếu `history.state?.trip`. |
| **HIGH-04 (Vòng 2)** | High | Mapping `Station` viết tay ở 4 nơi (`StationRepositoryImpl.save`, `toDomain`, `AdminCatalogServiceImpl.toStationDto`, `SearchTripsUseCaseImpl.toStationDto`). | Liệt kê tường minh cả 4 điểm mapping trong Phase M1 để không bỏ sót API public `/catalog/stations`. |
| **MEDIUM-04 (Vòng 2)** | Medium | `AdminStationsView.vue` dùng `newStation.id` cho `code` và `newStation.province` cho `city`. | Ghi chú rõ cấu trúc state khi tích hợp `latitude`/`longitude` vào `fetchStations()`, `newStation`, `startEditStation()`, `cancelEditStation()`. |
| **HIGH-05 (Vòng 3)** | High | `TripRepositoryImpl.toDomain()` tự dựng `Station.builder()` không map `latitude`/`longitude`, khiến `TripDto` mất tọa độ dù có `JOIN FETCH`. | Bổ sung `TripRepositoryImpl.toDomain()` thành điểm mapping thứ 5 bắt buộc trong Phase M1. |
| **HIGH-06 (Vòng 3)** | High | Leaflet mặc định dùng `z-index: 400..1000`, có thể đè lên sticky header/mobile bar (`z-30`) và Modal/Drawer (`z-50`). | Bọc `LeafletMap.vue` trong `relative isolate z-0 overflow-hidden` với chiều cao `h-56 sm:h-64` trên mobile. |
| **DOC-01 (Vòng 3)** | Low | Cần liên kết đầy đủ mã tài liệu chuẩn của dự án (`REQ-*`, `TBL-*`, `API-*`, `REDIS-*`, `FE-SCR-*`). | Bổ sung Mục **0. Mã tài liệu liên quan** ánh xạ trực tiếp từ `04.master-traceability-matrix.md` và cấp mã `API-CAT-04`. |
