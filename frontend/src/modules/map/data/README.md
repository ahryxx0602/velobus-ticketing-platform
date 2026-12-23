# Geographic Datasets & Tile Attribution (MAP-001 / MAP-002)

- **CRS:** EPSG:4326 (WGS84 Longitude/Latitude)
- **GeoJSON Files:**
  - `vietnam-boundary.json`: Vietnam national boundary (`ADM0_A3 = VNM`) extracted from **Natural Earth 1:10m Admin 0 Countries** (`ne_10m_admin_0_countries.geojson`).
  - `neighboring-land-mask.json`: All neighboring non-Vietnam land polygons intersecting the extended display envelope `[4.0, 99.0]..[26.0, 120.0]` (`IDN, MYS, CHN, KHM, LAO, THA, BRN, MMR, HKG, PHL, TWN, MAC, SCR`), excluding `VNM`, `PGA` (Spratly Islands), and the 7 Hoang Sa (Paracel Islands) polygons extracted from Natural Earth `CHN` (`111.19°E–112.74°E, 15.77°N–16.93°N`).
  - `vietnam-maritime-buffer.json`: 50 km geographic maritime & coastal buffer around `VNM` and Hoang Sa / Truong Sa archipelagos, computed using Custom Azimuthal Equidistant (`+proj=aeqd +lat_0=15.8 +lon_0=108.5 +datum=WGS84 +units=m +no_defs`) and verified against WGS84 ellipsoid geodesic distances (`49.805–50.026 km` from buffer boundary to source, `max |dev| = 0.195 km`).
- **License:** Natural Earth — Public Domain (CC0).
- **Basemap Tile Provider:** Esri `Canvas/World_Light_Gray_Base` (No-Labels raster basemap, `maxNativeZoom: 16`), with zero labeled fallback.
- **Last Verified:** 2026-12-22.
