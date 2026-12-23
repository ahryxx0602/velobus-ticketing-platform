# MAP-002 — Audit Report & Implementation Plan: Vietnam Map Masking & Island Label Replacement

> **Mã tài liệu:** `MAP-002-IMPLEMENTATION-REPORT`  
> **Trạng thái:** **Completed & Merged to `main` (`eb8d7f5`)** — Tài liệu này lưu lại kết quả Phase 0 Audit ban đầu; đặc tả kiến trúc & thông số triển khai cuối cùng (Natural Earth `1:10m`, `fillOpacity: 1.0`, AEQD 50 km buffer, tách Hoàng Sa khỏi `CHN`, xóa hoàn toàn `osmfr` fallback) được cập nhật chuẩn hóa tại [MAP-002-IMPLEMENTATION-PLAN.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/architecture/map/MAP-002-IMPLEMENTATION-PLAN.md).  
> **Phạm vi:** Frontend Only (`frontend/src/modules/map/`, `frontend/src/shared/components/map/`). **0% thay đổi Backend / Database / OSRM Infrastructure (`infrastructure/osrm/`).**

---

## 1. Current Implementation (Hiện trạng)
- **Leaflet & Wrapper:** `leaflet@^1.9.4`, `@types/leaflet@^1.9.23` tích hợp tại [LeafletMap.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/shared/components/map/LeafletMap.vue), được sử dụng bởi [TripRouteMap.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/shared/components/map/TripRouteMap.vue) (`SeatSelectionView.vue`) và [StationPickerMap.vue](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/shared/components/map/StationPickerMap.vue) (`AdminStationsView.vue`).
- **Tile Provider hiện tại:** `https://{s}.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png` trong [map.config.ts](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/map/config/map.config.ts).
- **Custom Island Labels hiện tại:** [island-label-layer.ts](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/map/layers/island-label-layer.ts) đang dùng `L.divIcon()` có nền `rgba(170,211,223,0.96)` (hình pill màu nước biển) đặt lên trên tile `osmfr`.
- **Masking hiện tại:** [vietnam-mask-layer.ts](file:///home/vanthanh/Ind-Project/Java/ticket-booking/frontend/src/modules/map/layers/vietnam-mask-layer.ts) đang dùng một đa giác 20 đỉnh thủ công (`VIETNAM_DISPLAY_POLYGON`) với `WORLD_OUTER_RING`, nên vẫn để lộ phần đất liền các nước lân cận nằm trong đa giác 20 đỉnh hoặc tạo vết cắt đường thẳng.
- **Layer Ordering hiện tại (`MAP_PANES`):** `velobusMaskPane` (250) → `velobusBoundaryPane` (260) → `velobusIslandLabelPane` (350) → `velobusRoutePane` (450) → `markerPane` (600).

---

## 2. Root Cause of Visible Chinese Labels (Nguyên nhân gốc)
1. **Embedded Raster Labels:** Tile provider hiện tại (`tile.openstreetmap.fr/osmfr`) là **raster PNG tile** đã render cứng toàn bộ chữ địa danh vào trong ảnh từ phía server. Khi zoom ở các mức khác nhau (`z=5..9`), các nhãn tiếng Trung tại khu vực Biển Đông (Hoàng Sa / Trường Sa) được vẽ sẵn trong ảnh tile.
2. **Overlay không phải Replacement:** Cách dùng `divIcon` có nền `#aad3df` chỉ che được một điểm cố định, khi zoom/pan hoặc ở vị trí lệch tâm, chữ gốc trên raster tile vẫn lộ ra bên dưới.

---

## 3. Selected Tile Strategy (Chiến lược Tile được xác minh)
Đã kiểm tra thực tế bằng `curl` với `User-Agent: Mozilla/5.0` và `Referer: http://localhost:5173/`:

| Tile Provider | URL | Kết quả kiểm tra thực tế | Quyết định |
|---|---|---|---|
| **Esri World Light Gray Base (No-Labels)** | `https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}` | **`HTTP/1.1 200 OK`**, `image/jpeg`, `Access-Control-Allow-Origin: *`, **0 API Key**, **Không có nhãn nhúng** | ✅ **Chọn làm Primary Basemap** |
| **CartoDB Voyager NoLabels** | `basemaps.cartocdn.com/...` | Trả ảnh `API KEY REQUIRED` khi truy cập từ `localhost` | ❌ Loại |
| **OpenStreetMap Standard** | `tile.openstreetmap.org/...` | Trả header `x-blocked: Access denied` với `Referer` local | ❌ Loại |
| **OpenStreetMap France (`osmfr`)** | `tile.openstreetmap.fr/osmfr/...` | Có nhãn nhúng sẵn trong raster PNG | ⚠️ Chỉ giữ làm fallback cuối nếu Esri không truy cập được |

- **Hệ quả kỹ thuật:** Vì `Esri World_Light_Gray_Base` hoàn toàn **không có nhãn chữ**, mọi chữ tiếng Trung ở Hoàng Sa & Trường Sa biến mất **100% tận gốc** ở mọi mức zoom (`z=5..16`), không cần bất kỳ hình chữ nhật che chữ nào!
- **Nhãn Tiếng Việt độc lập:** `island-label-layer.ts` sẽ render chữ thuần túy (transparent background, text-shadow sắc nét, không dùng pill che chữ) cho `QUẦN ĐẢO HOÀNG SA`, `QUẦN ĐẢO TRƯỜNG SA`, `BIỂN ĐÔNG`, và các thành phố lớn của Việt Nam (`Hà Nội`, `Hải Phòng`, `Đà Nẵng`, `Nha Trang`, `Đà Lạt`, `TP. Hồ Chí Minh`, `Cần Thơ`).

---

## 4. Geographic Buffer Strategy (Chiến lược Buffer Địa lý)
- **Phạm vi BUFFER:** Bao trọn đất liền Việt Nam + vùng biển đệm Biển Đông (bao gồm toàn bộ Quần đảo Hoàng Sa và Quần đảo Trường Sa) + khoảng đệm ven biển cho các tuyến đường ven biển/biên giới.
- **Không dùng buffer mét trực tiếp lên lat/lng chưa chiếu:** Toàn bộ dữ liệu ranh giới được xử lý trước (pre-processed) trên hệ tọa độ `EPSG:4326` từ **Natural Earth 1:50m Admin 0 Countries** (Public Domain, đã kiểm chứng `HTTP/2 200` tại `raw.githubusercontent.com/nvkelso/natural-earth-vector`).

---

## 5. Masking Strategy (Chiến lược Che phủ Ngoài Lãnh thổ)
Thay vì đa giác cắt thô 20 đỉnh (`VIETNAM_DISPLAY_POLYGON`), triển khai **Neighboring-Country Land Masking**:
1. **Dữ liệu tĩnh cục bộ (Pre-extracted từ Natural Earth 1:50m, lưu trong `frontend/src/modules/map/data/`):**
   - `vietnam-boundary.json`: Đường biên giới đất liền + hải đảo Việt Nam (`ISO_A3 = VNM`), vẽ lên `velobusBoundaryPane` (zIndex `260`).
   - `neighboring-land-mask.json`: Đa giác **đất liền** của các quốc gia lân cận trong vùng hiển thị (`CHN`, `LAO`, `KHM`, `THA`, `MMR`, `MYS`, `PHL`, `BRN`, `IDN`, `TWN`), vẽ lên `velobusMaskPane` (zIndex `250`) với nền che đồng bộ theme (`#e2e8f0` opacity `0.88` ở Light mode, `#0f172a` ở Dark mode).
2. **Ưu điểm:**
   - **Đất liền các nước lân cận bị che sạch sẽ** theo đúng đường biên giới quốc gia thực tế (không phải hình chữ nhật).
   - **Toàn bộ vùng biển (Maritime Buffer), đất liền Việt Nam, Hoàng Sa và Trường Sa hoàn toàn không bị che**, luôn hiển thị sáng rõ.
   - **Không phụ thuộc tải GeoJSON qua mạng** (dữ liệu đóng gói cục bộ < 80KB, có try/catch guard nếu parse lỗi).

---

## 6. Files to Modify / Create
- **Tạo mới (Frontend Data):**
  - `frontend/src/modules/map/data/vietnam-boundary.json` (Natural Earth 1:50m `VNM`)
  - `frontend/src/modules/map/data/neighboring-land-mask.json` (Natural Earth 1:50m các nước lân cận trong bbox Biển Đông)
- **Cập nhật (Frontend Map Module & UI):**
  - `frontend/src/modules/map/config/map.config.ts` (chuyển `primaryTileUrl` sang Esri `World_Light_Gray_Base`, `maxZoom: 16`, cập nhật attribution)
  - `frontend/src/modules/map/layers/vietnam-mask-layer.ts` (dùng `L.geoJSON` render `neighboring-land-mask.json` trên `velobusMaskPane` và `vietnam-boundary.json` trên `velobusBoundaryPane`)
  - `frontend/src/modules/map/layers/island-label-layer.ts` (render nhãn thuần `QUẦN ĐẢO HOÀNG SA`, `QUẦN ĐẢO TRƯỜNG SA`, `BIỂN ĐÔNG` và các đô thị Việt Nam, bỏ nền pill che chữ)
  - `frontend/src/modules/map/data/README.md` (ghi rõ nguồn Natural Earth 1:50m & Esri attribution)
  - `frontend/src/modules/map/__tests__/map-layers.spec.ts` (unit test cho mask layer & island label layer, không trùng lặp, cleanup chuẩn)
- **Không sửa:** Backend Spring Boot, Database, Migrations, `infrastructure/osrm/`, `SeatSelectionView.vue`, `AdminStationsView.vue`.

---

## 7. Dependencies Required
- **0 dependency mới.** Dùng trực tiếp `L.geoJSON` và `L.tileLayer` có sẵn trong `leaflet@^1.9.4`.

---

## 8. Potential Regressions
- **Esri `World_Light_Gray_Base` `maxZoom`:** Hỗ trợ zoom tới mức `16` (đủ chi tiết tới từng đường phố tại bến xe). Nếu vượt quá `16` sẽ bị blank tile — cần khóa `maxZoom: 16` (hoặc đặt `maxNativeZoom: 16`, `maxZoom: 18` để Leaflet tự scale mượt khi zoom 17–18!).
- **Dark Mode:** `World_Light_Gray_Base` khi áp filter `invert(1)` của Dark Mode sẽ thành nền tối rất đẹp; lớp mask cần đổi màu theo theme hoặc dùng CSS variable / class `dark:`.
- **Vitest `happy-dom`:** Cần mock `L.geoJSON` trong `map-components.spec.ts` và `map-layers.spec.ts`.

---

## 9. Testing Plan
1. **Unit Tests (`Vitest`):** Test `vietnam-mask-layer.ts` (đặt đúng `pane: velobusMaskPane` & `velobusBoundaryPane`, không crash khi GeoJSON rỗng) và `island-label-layer.ts` (render đủ `QUẦN ĐẢO HOÀNG SA`, `QUẦN ĐẢO TRƯỜNG SA`, zoom visibility, cleanup `zoomend`).
2. **Visual & Browser Verification (Playwright / Trình duyệt):** Chụp và đối chiếu 5 góc nhìn bắt buộc:
   - Toàn cảnh Việt Nam (`zoom 5–6`)
   - Zoom Quần đảo Hoàng Sa
   - Zoom Quần đảo Trường Sa
   - Zoom tuyến ven biển (ví dụ HCM → Vũng Tàu / Nha Trang)
   - Zoom vùng biên giới (ví dụ Hà Nội → Sa Pa / Móng Cái)
3. **Regression:** Chạy toàn bộ `npx vitest run` & `npm run build`.
