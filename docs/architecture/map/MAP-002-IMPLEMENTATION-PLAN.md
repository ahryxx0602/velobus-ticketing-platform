# MAP-002 – VIETNAM MAP TILE, OPAQUE MASK, BUFFER & ISLAND LABEL IMPLEMENTATION PLAN

> **Status:** **Implemented, Verified & Merged to `main` (`eb8d7f5`)**  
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
  - Loại trừ tuyệt đối `VNM` (Việt Nam), `PGA` (Spratly Islands — Quần đảo Trường Sa), và **7 polygon của Quần đảo Hoàng Sa** vốn bị Natural Earth 1:10m gộp trong feature `CHN` (`41 -> 34` polygons, vùng `111.19°E–112.74°E, 15.77°N–16.93°N`).
  - Render với `fillOpacity: 1.0` (`OPAQUE`) trên `velobusMaskPane`.
- **50 km Geographic Buffer (`vietnam-maritime-buffer.json`):**
  - Tính trên phép chiếu **Custom Azimuthal Equidistant (AEQD)** đặt tâm tại `(15.8°N, 108.5°E)` (`+proj=aeqd +lat_0=15.8 +lon_0=108.5 +datum=WGS84 +units=m +no_defs`) — tránh biến dạng tỷ lệ của UTM Zone 48N ở miền Trung, Hoàng Sa và Trường Sa.
  - Áp dụng cho ranh giới Việt Nam (`VNM`) + các điểm đảo chính tại Hoàng Sa & Trường Sa, tách biệt hoàn toàn khỏi `neighboring-land-mask.json` và `MAP_CONFIG.vietnamBounds`.
  - **Kết quả kiểm tra khoảng cách trắc địa WGS84 (Vincenty Inverse, đo từ biên buffer về biên gốc):**
    - Trường Sa Lớn (Ring #0): `49.843–50.000 km` (`mean 49.922 km`)
    - Sinh Tồn / Nam Yết (Ring #1): `49.830–50.000 km` (`mean 49.919 km`)
    - Song Tử Tây (Ring #2): `49.870–50.000 km` (`mean 49.937 km`)
    - Mainland + ven biển VN (Ring #3): `49.805–50.026 km` (`mean 49.939 km`, `max |dev| = 0.195 km`)
    - Hoàng Sa (Ring #4): `49.924–50.000 km` (`mean 49.983 km`)
  - Topology của cả 3 file GeoJSON đều hợp lệ (`is_valid == True`).

---

## 3. Tile Provider & Island Label Configuration (`MAP-002-A` / `MAP-002-D`)

- **Primary Basemap:** `https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}` (`maxNativeZoom: 16`, `maxZoom: 18`).
- **Fallback Removal:** Đã xóa hoàn toàn `osmfr` fallback và cơ chế tự động chèn layer thứ 2 khi `tileerror`, thay bằng badge cảnh báo nhẹ `data-testid="map-tile-warning"` (`bottom-7 left-2` để không bị thanh attribution che trên Mobile) khi mất nhiều tile liên tiếp.
- **Island Labels:** `QUẦN ĐẢO HOÀNG SA` (`15.25°N, 112.1°E`) và `QUẦN ĐẢO TRƯỜNG SA` (`9.15°N, 113.0°E`) hiển thị xuyên suốt zoom `5..18` với `iconSize: [164, 18]` tránh đè lên nhãn đô thị và chấm đỏ đảo.

---

## 4. Verification & Known Limitations

- **Tests & Build:** `npx vitest run` cho 3 suite map (`map-layers.spec.ts`, `routing-adapter.spec.ts`, `map-components.spec.ts`) đạt `3/3 files (10/10 tests)` passed; `npm run build` thành công (`LeafletMap` chunk `634.71 kB`, `gzip: 222.36 kB`).
- **Visual Check (Playwright Chromium `148.0.7778.96`):** Đã chụp và kiểm tra ở `1280×800` & `375×812` tại zoom `5, 7, 10, 14, 18` — không nhân đôi nhãn, không đè chữ ở zoom 5. Tuy nhiên môi trường sandbox không có internet nên tile raster Esri chưa tải được trong lúc chụp (`net::ERR_INTERNET_DISCONNECTED`), cần xác nhận trực quan thêm 1 lần trên trình duyệt có kết nối mạng.
- **Esri Policy:** `World_Light_Gray_Base` yêu cầu giữ nguyên attribution và cần xem xét self-hosted vector tiles nếu triển khai thương mại quy mô lớn.
