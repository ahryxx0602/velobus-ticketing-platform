# MAP-001 — Kế Hoạch Triển Khai Chia Nhỏ (Tiếng Việt)

> **Tham chiếu:** `MAP-001-VIETNAM-ROUTING-IMPLEMENTATION-SPEC` & [MAP-001-REPOSITORY-AUDIT.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/architecture/map/MAP-001-REPOSITORY-AUDIT.md)  
> **Nguyên tắc:** Giữ nguyên Spring Boot Backend & DB hiện tại; mở rộng theo kiến trúc **Additive** phía trên `shared/components/map/` hiện có.

---

## Giai đoạn 0 — Audit & Chuẩn hóa (Hoàn tất — Chờ duyệt Gate A)
- [x] Khảo sát tiến độ Leaflet hiện tại (`LeafletMap.vue`, `TripRouteMap.vue`, `StationPickerMap.vue`).
- [x] Đánh giá xung đột cấu trúc Frontend (`reka-ui/shadcn-vue` thay cho PrimeVue; giữ `shared/components/map/` làm UI wrapper).
- [ ] **Gate A:** Người dùng phê duyệt kế hoạch chia nhỏ trước khi sửa code.

---

## Giai đoạn 1 — Nền tảng Địa lý Việt Nam & Feature Flags (`frontend/src/modules/map/`)
**Mục tiêu:** Tách cấu hình bản đồ, Feature Flags và lớp che phủ ngoài lãnh thổ bằng GeoJSON xác thực.
- **1.1. Feature Flags & Config (`config/`):**
  - `map-feature-flags.ts`: `{ vietnamMask, customIslandLabels, osrmRouting, waypointRouting }` đọc từ `import.meta.env`.
  - `map.config.ts`: `VIETNAM_BOUNDS`, `minZoom`, `maxZoom`, `maxBoundsViscosity: 1.0`, cấu hình tile provider (hỗ trợ chuyển đổi sạch giữa tile không nhãn hoặc OSM-FR fallback).
- **1.2. Verified GeoJSON & Masking (`data/`, `layers/`):**
  - Chuẩn bị GeoJSON biên giới Việt Nam + đa giác các nước lân cận (từ Natural Earth 1:10m / OpenStreetMap verified, có file `data/README.md` ghi rõ nguồn, license, CRS `EPSG:4326`).
  - `vietnam-mask-layer.ts`: Dùng **Leaflet Panes** (`maskPane` zIndex 250, `islandLabelPane` zIndex 350, `routePane` zIndex 450, `markerPane` zIndex 600) để lớp che phủ luôn nằm dưới tuyến đường và ghim bến xe.
  - **Giải quyết dứt điểm nhãn nước ngoài trên biển:** Đánh giá dùng tile vector/raster không nhãn (không bị `API KEY REQUIRED` như CartoDB miễn phí) hoặc giữ fallback OSM-FR kết hợp lớp nhãn Tiếng Việt chuẩn.

---

## Giai đoạn 2 — Nhãn Chủ Quyền Hoàng Sa & Trường Sa Độc Lập
**Mục tiêu:** Quản lý nhãn `QUẦN ĐẢO HOÀNG SA` và `QUẦN ĐẢO TRƯỜNG SA` qua dữ liệu cấu hình độc lập.
- Tạo `data/island-labels.ts` với kiểu `IslandLabelConfig` (`id`, `name`, `subTitle`, `latitude`, `longitude`, `minZoom`, `maxZoom`).
- Tạo `layers/island-label-layer.ts` render lên `islandLabelPane`, hỗ trợ `minZoom`/`maxZoom`, tự động cleanup khi unmount, không trùng lặp nhãn, tương phản tốt trên cả Light/Dark mode.

---

## Giai đoạn 3 — Hạ tầng OSRM Self-Hosted với Docker (`infrastructure/osrm/`)
**Mục tiêu:** Dựng dịch vụ định tuyến đường bộ độc lập, tái lập được, không phụ thuộc `router.project-osrm.org`.
- Tạo cấu trúc `infrastructure/osrm/`:
  - `docker-compose.yml` (pin version `osrm/osrm-backend:v5.27.1` hoặc bản ổn định tương đương, healthcheck, giới hạn RAM).
  - `scripts/download-vietnam-pbf.sh` (tải extract từ Geofabrik `vietnam-latest.osm.pbf`, bỏ qua khỏi Git qua `.gitignore`).
  - `scripts/prepare-osrm.sh` (`osrm-extract` → `osrm-partition` → `osrm-customize` theo thuật toán `mld`).
  - `scripts/start-osrm.sh` & `scripts/healthcheck.sh`.
- Cấu hình Reverse Proxy / CORS cho phép Frontend gọi `/route/v1/driving/...` ở dev và production HTTPS (không đi qua Spring Boot).
- Tạo tài liệu vận hành `docs/architecture/map/MAP-001-OPERATIONS.md`.

---

## Giai đoạn 4 — Frontend Routing Adapter (`frontend/src/modules/map/routing/`)
**Mục tiêu:** Tách hoàn toàn logic gọi OSRM ra khỏi `TripRouteMap.vue`.
- `routing.interface.ts`: `RoutingProvider`, `RouteRequest`, `RouteWaypoint`, `RouteResult`, `SnappedWaypoint`, `RouteLeg`.
- `waypoint-validator.ts`: Kiểm tra `waypoints.length >= 2`, tọa độ hữu hạn trong phạm vi `[-90,90]` / `[-180,180]`, thứ tự duy nhất, ngưỡng `snappingDistance` (cảnh báo nếu điểm dừng bị snap quá xa đường).
- `osrm.adapter.ts`: Gọi `GET /route/v1/driving/{lng},{lat};...?overview=full&geometries=geojson&steps=true&alternatives=false`, hỗ trợ `AbortController` timeout/cancellation, chuyển đổi `[lng, lat]` → `[lat, lng]` tường minh.
- `route-error.ts`: Xử lý đủ mã lỗi OSRM (`NoRoute`, `NoSegment`, `InvalidUrl`, `TooBig`, timeout, network, malformed JSON).
- `route-cache.ts`: Cache theo `(waypoints, profile, datasetVersion)` với TTL + giới hạn kích thước (bounded LRU/Map), không cache kết quả lỗi.

---

## Giai đoạn 5 — Tích hợp vào Leaflet Components Hiện Có
**Mục tiêu:** Nâng cấp `LeafletMap.vue` & `TripRouteMap.vue` nhưng giữ 100% tương thích ngược.
- `LeafletMap.vue`: Tích hợp `vietnam-mask-layer.ts` & `island-label-layer.ts` theo Feature Flags và Leaflet Panes.
- `TripRouteMap.vue`: Chuyển từ `fetch` trực tiếp sang dùng `OsrmRoutingAdapter` + `RouteCache`:
  - Hiển thị đầy đủ loading, error, retry, và fallback (ghi rõ *"ước tính trực quan"* nếu OSRM tạm ngưng, không ngụy tạo là đường bộ).
  - Hỗ trợ hiển thị marker điểm dừng trung gian đánh số (khi dữ liệu sẵn sàng).
  - Tuyệt đối không ghi đè giờ khởi hành/giờ đến của chuyến xe.

---

## Giai đoạn 6 — Kiểm thử Hồi quy & Sẵn sàng Phát hành (Gate B)
- Unit tests (`Vitest`): `coordinate-converter`, `waypoint-validator`, `osrm.adapter`, `route-normalizer`, `route-cache`, `island-label-layer`.
- Integration tests: Test kết nối thực tế tới container `osrm-routed` (tuyến 2 điểm, nhiều điểm, lỗi `NoRoute`, timeout, restart).
- Regression tests: Chạy toàn bộ `vitest run` (`230+` tests), `vue-tsc --noEmit`, `npm run build`, và kiểm tra luồng đặt vé/chọn ghế không bị ảnh hưởng.
- Xuất báo cáo `MAP-001-TEST-REPORT.md` và trình duyệt **Gate B**.
