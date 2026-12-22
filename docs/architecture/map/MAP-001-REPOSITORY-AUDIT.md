# MAP-001 — Báo Cáo Audit Kho Lưu Trữ & Đánh Giá Tiến Độ Hiện Tại (Phase 0 Repository Audit)

> **Mã tài liệu:** `MAP-001-REPOSITORY-AUDIT`  
> **Trạng thái:** Phase 0 Completed — **Audit Gate A (Chờ người dùng phê duyệt trước khi code)**  
> **Nhánh Git hiện tại:** `fix/fe-narrow-tables-and-operator-guard` (`1073d8b`)  
> **Ngôn ngữ:** Tiếng Việt (kèm thuật ngữ đối chiếu Tiếng Anh từ `MAP-001-VIETNAM-ROUTING-IMPLEMENTATION-SPEC`)

---

## 1. Đánh giá tiến độ Leaflet đã triển khai (Current Implementation Progress)

Trước khi nhận đặc tả `MAP-001`, dự án đã triển khai thành công giai đoạn nền tảng bản đồ (`Phase M1–M4` trong [leaflet-map-and-realistic-seeding-plan.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/architecture/leaflet-map-and-realistic-seeding-plan.md)). Bảng dưới đây đối chiếu chính xác mức độ hoàn thành so với `MAP-001`:

| Hạng mục trong `MAP-001` | Trạng thái hiện tại | Dẫn chứng thực tế trong Repo | Khoảng trống cần làm tiếp (Gap) |
|---|---|---|---|
| **Leaflet & Types** | ✅ **Đã có (100%)** | `frontend/package.json`: `leaflet@^1.9.4`, `@types/leaflet@^1.9.23` | Không cần cài thêm thư viện map khác. |
| **Core Map Component** | ✅ **Đã có (85%)** | `frontend/src/shared/components/map/LeafletMap.vue` (lifecycle `remove()`, `ResizeObserver` guard, `L.divIcon`, `isolate z-0`, `VIETNAM_BOUNDS`) | Cần tách các layer địa lý (GeoJSON mask, island labels) ra file riêng theo kiến trúc phân lớp và dùng `L.map.createPane()` chuẩn xác hơn. |
| **Screen Consumers** | ✅ **Đã có (100%)** | `SeatSelectionView.vue` (`TripRouteMap.vue`), `AdminStationsView.vue` (`StationPickerMap.vue`) | Giữ nguyên interface props để không gây regression (`0% breaking change`). |
| **Station GPS Coordinates** | ✅ **Đã có (100%)** | Backend `Station`, `TripDto`, `API-CAT-04` (`GET /catalog/trips/{id}`) + 20 bến xe có tọa độ thật trong `seed-realistic-data.py` | **Lưu ý:** Backend protection từ Phase 0 trở đi — giữ nguyên, không sửa thêm Backend. |
| **Vietnam Focus & Masking** | ⚠️ **Một phần (30%)** | `LeafletMap.vue` đã có `VIETNAM_BOUNDS`, `minZoom: 5`, `maxBoundsViscosity: 1.0` | Chưa dùng **verified GeoJSON** (Vietnam boundary + neighboring countries mask); trước đó thử mask đa giác thủ công bị thô nên đã tạm bỏ. |
| **Hoàng Sa & Trường Sa Labels** | ⚠️ **Một phần (60%)** | `LeafletMap.vue` đã hiển thị `★ Quần đảo Hoàng Sa (Việt Nam)` & `★ Quần đảo Trường Sa (Việt Nam)` | Đang dùng tile `openstreetmap.fr/osmfr` (có sẵn chữ trên tile biển) + divIcon nền `#aad3df` che lên. Nếu đổi sang **no-label tile / vector tile** không bị `API KEY REQUIRED`, nhãn sẽ sạch tuyệt đối ở mọi mức zoom. |
| **Frontend Routing Adapter** | ⚠️ **Một phần (25%)** | `TripRouteMap.vue` đang gọi trực tiếp `fetch('https://router.project-osrm.org/...')` + cache `Map` đơn giản | Vi phạm nguyên tắc tách lớp: UI component đang gọi thẳng OSRM; chưa có `RoutingProvider`, `OsrmRoutingAdapter`, `WaypointValidator`, `RouteNormalizer`, typed errors, bounded TTL cache. |
| **Ordered Waypoints** | ❌ **Chưa có (0%)** | `TripDto` chỉ có 2 điểm (`departure`, `arrival`) | Backend chưa có bảng/API `intermediate_stops`. Adapter mới sẽ hỗ trợ `waypoints[]` tổng quát, hiện truyền 2 điểm `[departure, arrival]`. |
| **Self-hosted OSRM Docker** | ❌ **Chưa có (0%)** | Chưa có thư mục OSRM trong repo | Cần dựng `infrastructure/osrm/` (`osrm-extract`, `osrm-partition`, `osrm-customize`, `osrm-routed --algorithm mld`), tách biệt hoàn toàn với Spring Boot & `docker-compose.prod.yml`. |

---

## 2. Đánh giá ảnh hưởng đến Cấu trúc Frontend (Frontend Architecture Impact)

### 2.1. Sơ đồ phụ thuộc hiện tại (`Screen → Map Component → Data Source`)
```text
SeatSelectionView.vue
  └── TripRouteMap.vue (gọi thẳng fetch OSRM + tự tính Haversine)
        └── LeafletMap.vue (quản lý L.map, tileLayer, markers, polyline, island labels)

AdminStationsView.vue
  └── StationPickerMap.vue
        └── LeafletMap.vue
```

### 2.2. Xung đột giữa Spec `MAP-001` và Repo thực tế (Cần hòa giải)
1. **UI Kit (`PrimeVue` vs `reka-ui / shadcn-vue`):**
   - Spec mục `2.2` ghi *"Preserve PrimeVue"*, nhưng repo thực tế đã hoàn tất migration sang **`reka-ui` + `shadcn-vue` + Tailwind CSS v4** (không còn PrimeVue).
   - **Quyết định:** Giữ nguyên `reka-ui` / `shadcn-vue` và design tokens hiện tại.
2. **Thư mục `frontend/src/modules/map/` vs `frontend/src/shared/components/map/`:**
   - Spec mục `11` đề xuất tạo mới `frontend/src/modules/map/` (gồm `VeloBusMap.vue`, `RoutePolyline.vue`...). Nếu tạo lại toàn bộ component UI sẽ trùng lặp với `LeafletMap.vue`, `TripRouteMap.vue`, `StationPickerMap.vue` đang chạy ổn và đã có unit test (`230/230 tests pass`).
   - **Giải pháp không xung đột (Additive & Zero-Regression):**
     - **Giữ nguyên** `frontend/src/shared/components/map/` (`LeafletMap.vue`, `TripRouteMap.vue`, `StationPickerMap.vue`) làm tầng Presentation và giữ nguyên props public của chúng.
     - **Bổ sung** `frontend/src/modules/map/` chỉ chứa các lớp nghiệp vụ mới còn thiếu:
       - `config/` (`map.config.ts`, `routing.config.ts`, `map-feature-flags.ts`)
       - `data/` (`island-labels.ts`, `vietnam-geo.ts` / verified GeoJSON)
       - `layers/` (`vietnam-mask-layer.ts`, `island-label-layer.ts`)
       - `routing/` (`routing.interface.ts`, `osrm.adapter.ts`, `waypoint-validator.ts`, `route-normalizer.ts`, `route-cache.ts`, `route-error.ts`)
     - `TripRouteMap.vue` và `LeafletMap.vue` chỉ cần gọi vào `OsrmRoutingAdapter` và `layers/` thông qua **Feature Flags**, giữ nguyên fallback hiện có.
3. **Dữ liệu điểm dừng trung gian (`Intermediate Stops`):**
   - Bảng audit dữ liệu hiện có:

| Trường dữ liệu | Nguồn hiện tại | Kiểu dữ liệu | Sẵn sàng? |
|---|---|---|---|
| Origin / Destination Station | `TripDto` / `StationDto` | `string` (`code`, `name`, `city`) | ✅ Có |
| Origin / Destination Coordinates | `TripDto` (`departureLatitude/Longitude`, `arrivalLatitude/Longitude`) & `StationDto` | `number \| null` | ✅ Có |
| Intermediate Stops & Ordering | Không có trong `TripDto` / DB | N/A | ❌ **Không có (Blocked by Backend Contract)** |

   - Vì `MAP-001` cấm sửa Backend/DB từ giai đoạn này, `OsrmRoutingAdapter` vẫn thiết kế chuẩn `waypoints: RouteWaypoint[]` theo thứ tự (hỗ trợ 2..N điểm cho tương lai), còn hiện tại `TripRouteMap.vue` truyền `[origin, destination]`.

---

## 3. Baseline Verification (Trước khi triển khai `MAP-001`)
- **Frontend Unit Tests (`npx vitest run`):** `20/20` test files (`230/230` tests) pass (gồm `map-components.spec.ts` 3/3 pass).
- **Frontend Production Build (`npm run build`):** Thành công (`LeafletMap` chunk `44.94 kB gzip`).
- **Nginx CSP (`frontend/nginx.conf`):** Đã có `img-src https:` và `connect-src https://router.project-osrm.org`; khi triển khai self-hosted OSRM ở production, sẽ cập nhật `connect-src` trỏ tới domain OSRM nội bộ/reverse-proxy thay vì public demo server.
- **Uncommitted changes:** Đang chứa các thay đổi từ Telegram Bot + Phase M1–M4 trước đó trên nhánh `fix/fe-narrow-tables-and-operator-guard`. Cần giữ nguyên toàn bộ, không xóa/ghi đè.
