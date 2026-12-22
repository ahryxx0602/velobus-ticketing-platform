# Geographic Datasets & Tile Attribution (MAP-001 / MAP-002)

- **CRS:** EPSG:4326 (WGS84 Longitude/Latitude)
- **GeoJSON Files:**
  - `vietnam-boundary.json`: Vietnam national boundary (`ADM0_A3 = VNM`) extracted from **Natural Earth 1:50m Admin 0 Countries** (`ne_50m_admin_0_countries.geojson`).
  - `neighboring-land-mask.json`: Neighboring country land polygons (`CHN`, `LAO`, `KHM`, `THA`, `MMR`, `MYS`, `PHL`, `BRN`, `IDN`, `TWN`, `SGP`) extracted from **Natural Earth 1:50m** for outside-country land masking while preserving the maritime buffer.
- **License:** Natural Earth — Public Domain (CC0).
- **Basemap Tile Provider:** Esri `Canvas/World_Light_Gray_Base` (No-Labels raster basemap, `maxNativeZoom: 16`), ensuring zero foreign/Chinese island labels in tiles.
- **Island Coordinates (Verified):**
  - `QUẦN ĐẢO HOÀNG SA`: 16.50°N, 112.00°E (Huyện đảo Hoàng Sa, TP. Đà Nẵng).
  - `QUẦN ĐẢO TRƯỜNG SA`: 10.00°N, 114.30°E (Huyện đảo Trường Sa, Tỉnh Khánh Hòa).
- **Last Verified:** 2026-12-22.
