# MAP-001 — Modular Implementation Plan (English)

> **Reference:** `MAP-001-VIETNAM-ROUTING-IMPLEMENTATION-SPEC` & [MAP-001-REPOSITORY-AUDIT.md](file:///home/vanthanh/Ind-Project/Java/ticket-booking/docs/architecture/map/MAP-001-REPOSITORY-AUDIT.md)  
> **Core Principle:** Zero modifications to Spring Boot backend, database schemas, or existing API contracts; additive architecture layered cleanly on top of existing `frontend/src/shared/components/map/`.

---

## Phase 0 — Repository Audit & Reconciliation (Completed — Awaiting Gate A)
- [x] Audited existing Leaflet setup (`leaflet@^1.9.4`, `LeafletMap.vue`, `TripRouteMap.vue`, `StationPickerMap.vue`).
- [x] Reconciled spec vs. codebase differences (`reka-ui`/`shadcn-vue` instead of PrimeVue; preserved `shared/components/map/` wrappers; flagged lack of backend `intermediate_stops` table).
- [ ] **Gate A:** Obtain explicit user approval before modifying application source code.

---

## Phase 1 — Vietnam Geographic Foundation & Feature Flags (`frontend/src/modules/map/`)
**Goal:** Isolate map configuration, feature flags, and verified GeoJSON masking layers.
- **1.1. Config & Feature Flags (`config/`):**
  - `map-feature-flags.ts`: `MapFeatureConfig` (`vietnamMask`, `customIslandLabels`, `osrmRouting`, `waypointRouting`).
  - `map.config.ts`: Verified `VIETNAM_BOUNDS`, zoom limits (`minZoom: 5`, `maxZoom: 18`), `maxBoundsViscosity: 1.0`, and tile provider configuration.
- **1.2. Verified GeoJSON & Masking (`data/`, `layers/`):**
  - Curate verified EPSG:4326 GeoJSON datasets (Vietnam boundary + neighboring countries land polygons) with documented source, license, and verification date in `data/README.md`.
  - `vietnam-mask-layer.ts`: Use dedicated Leaflet Panes (`maskPane`, `islandLabelPane`, `routePane`, `markerPane`) so neighboring-country masking never obscures routes or station pins.

---

## Phase 2 — Independent Hoang Sa & Truong Sa Labels
**Goal:** Render `QUẦN ĐẢO HOÀNG SA` and `QUẦN ĐẢO TRƯỜNG SA` independently of base tile providers.
- Create `data/island-labels.ts` using `IslandLabelConfig` with verified geographic coordinates and zoom visibility rules.
- Create `layers/island-label-layer.ts` attached to `islandLabelPane` with proper cleanup, contrast styling (Light/Dark themes), and duplicate prevention.

---

## Phase 3 — Self-Hosted OSRM Infrastructure (`infrastructure/osrm/`)
**Goal:** Deploy an independent, reproducible OSRM routing service via Docker.
- Create `infrastructure/osrm/`:
  - `docker-compose.yml` (pinned `osrm/osrm-backend` version, health checks, memory limits, isolated network).
  - `scripts/download-vietnam-pbf.sh`, `scripts/prepare-osrm.sh` (`osrm-extract` → `osrm-partition` → `osrm-customize` with `--algorithm mld`), `scripts/start-osrm.sh`, `scripts/healthcheck.sh`.
  - `.env.example` & `data/.gitkeep` (exclude `.osm.pbf` and `.osrm*` binaries from Git).
- Configure CORS and reverse-proxy routing for browser access without adding any Spring Boot proxy endpoints.
- Document operations and recovery in `docs/architecture/map/MAP-001-OPERATIONS.md`.

---

## Phase 4 — Frontend Routing Adapter (`frontend/src/modules/map/routing/`)
**Goal:** Decouple OSRM HTTP/GeoJSON logic from Vue presentation components.
- `routing.interface.ts`: Provider-agnostic `RoutingProvider`, `RouteRequest`, `RouteWaypoint`, `RouteResult`.
- `waypoint-validator.ts`: Validate coordinate bounds, finiteness, ordering, and post-response snapping distance threshold.
- `osrm.adapter.ts`: Call `GET /route/v1/driving/{coords}?overview=full&geometries=geojson&steps=true&alternatives=false`, handle `AbortController` timeouts/cancellation, and perform explicit `[lng, lat]` → `[lat, lng]` conversion.
- `route-error.ts`: Typed handling for OSRM status codes (`NoRoute`, `NoSegment`, `InvalidQuery`, `TooBig`) and network/HTTP failures.
- `route-cache.ts`: Bounded TTL cache keyed by ordered waypoints, profile, and `OSRM_DATASET_VERSION` (never caches failed requests).

---

## Phase 5 — Presentation Integration (`shared/components/map/`)
**Goal:** Wire the new layers and routing adapter into `LeafletMap.vue` and `TripRouteMap.vue` with zero regressions.
- Update `LeafletMap.vue` to mount the pane-ordered GeoJSON mask and independent island label layer behind feature flags.
- Refactor `TripRouteMap.vue` to consume `OsrmRoutingAdapter` instead of raw `fetch()`, keeping explicit loading/error/retry states and never fabricating straight lines as road routes.
- Keep `SeatSelectionView.vue` and `AdminStationsView.vue` props backward-compatible and preserve existing trip schedules.

---

## Phase 6 — Regression Testing & Release Readiness (Gate B)
- Unit tests (`Vitest`): Coordinate converter, waypoint validator, OSRM adapter, route normalizer, route cache, island label layer.
- Integration tests against self-hosted `osrm-routed` (2-point, multi-waypoint, `NoRoute`, timeout, restart).
- Full frontend regression (`npx vitest run`, `vue-tsc --noEmit`, `npm run build`) and booking flow verification.
- Deliver `MAP-001-TEST-REPORT.md` and request **Gate B** approval prior to merge/deployment.
