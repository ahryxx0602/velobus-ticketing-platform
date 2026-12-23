# MAP-002 – VIETNAM MAP TILE, OPAQUE MASK, BUFFER & ISLAND LABEL IMPLEMENTATION PLAN

> **Branch:** `feat/map-002-opaque-mask-buffer` (branched from `fix/fe-narrow-tables-and-operator-guard` @ `8d1173bea88633e8c57800dcc169e4d4caf13181`)  
> **Scope:** Frontend Only (`frontend/src/modules/map/`, `frontend/src/shared/components/map/`). Zero changes to Spring Boot Backend, Database, API Contracts, or `infrastructure/osrm/`.

---

## 1. Approved Architecture & Layer Ordering

```text
LeafletMap.vue (Container: relative isolate z-0 overflow-hidden)
├── Base Layer: Esri Canvas/World_Light_Gray_Base (No-Labels, maxNativeZoom: 16, maxZoom: 18)
├── velobusMaskPane (zIndex: 250, pointerEvents: none)
│     └── neighbor-land-mask.json (Natural Earth 1:10m, fillOpacity: 1.0 OPAQUE)
├── velobusBoundaryPane (zIndex: 260, pointerEvents: none)
│     └── vietnam-maritime-buffer.json (50 km AEQD) + vietnam-boundary.json (VNM 1:10m)
├── velobusIslandLabelPane (zIndex: 350)
│     └── QUẦN ĐẢO HOÀNG SA, QUẦN ĐẢO TRƯỜNG SA (zoom 5..18), BIỂN ĐÔNG, Đô thị VN
├── velobusRoutePane (zIndex: 450, pointerEvents: none)
│     └── OSRM Route Polyline
└── markerPane (zIndex: 600) & popupPane (zIndex: 700)
      └── Station Markers, Intermediate Waypoints, Popups
```

---

## 2. Geographic Data Sources, Projection & Validation Methodology

- **Source & License:** **Natural Earth `1:10m Admin 0 Countries`** (`ne_10m_admin_0_countries.geojson`), Public Domain (CC0).
- **Outside-Country Opaque Mask (`neighboring-land-mask.json`):**
  - Lọc bằng spatial intersection với extended display envelope `[4.0, 99.0]..[26.0, 120.0]`, thu được 13 thực thể ngoài Việt Nam (`IDN, MYS, CHN, KHM, LAO, THA, BRN, MMR, HKG, PHL, TWN, MAC, SCR`).
  - Loại trừ tuyệt đối `VNM` (Việt Nam) và `PGA` (Spratly Islands — Quần đảo Trường Sa).
  - Render với `fillOpacity: 1.0` (`OPAQUE`) trên `velobusMaskPane`.
- **50 km Geographic Buffer (`vietnam-maritime-buffer.json`):**
  - Tính trên phép chiếu **Custom Azimuthal Equidistant (AEQD)** đặt tâm tại `(15.8°N, 108.5°E)` (`+proj=aeqd +lat_0=15.8 +lon_0=108.5 +datum=WGS84 +units=m +no_defs`) — tránh biến dạng tỷ lệ của UTM Zone 48N ở miền Trung, Hoàng Sa và Trường Sa.
  - Áp dụng cho ranh giới Việt Nam (`VNM`) + các điểm đảo chính tại Hoàng Sa & Trường Sa, tách biệt hoàn toàn khỏi `neighboring-land-mask.json` và `MAP_CONFIG.vietnamBounds`.
  - **Kết quả kiểm tra khoảng cách trắc địa WGS84 (`pyproj.Geod`):**
    - Hoàng Sa: `49.94 km`
    - Trường Sa Lớn: `49.86 km`
    - Song Tử Tây: `49.88 km`
    - Mũi Cà Mau: `51.95 km`
    - Tâm TP. Đà Nẵng (cách bờ biển ~13 km): `63.72 km`
  - Topology của cả 3 file GeoJSON đều đã được kiểm chứng hợp lệ (`is_valid == True`).

---

## 3. Tile Provider Configuration (`MAP-002-A`)

- **Primary Basemap:** `https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}` (`maxNativeZoom: 16`, `maxZoom: 18`).
- **Fallback Removal:** Đã xóa hoàn toàn `osmfr` fallback và cơ chế tự động chèn layer thứ 2 khi `tileerror`, thay bằng badge cảnh báo nhẹ `data-testid="map-tile-warning"` khi mất nhiều tile liên tiếp.

---

## 4. Known Limitations

- Kiểm chứng screenshot Playwright headless chưa chạy được do môi trường hiện tại chưa tải binary Chromium (`/home/vanthanh/.cache/ms-playwright/chromium_headless_shell-1260`).
- Esri `World_Light_Gray_Base` yêu cầu giữ nguyên attribution và cần xem xét self-hosted vector tiles nếu triển khai thương mại quy mô lớn.
