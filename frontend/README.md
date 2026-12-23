# 🖥️ VeloBus Frontend — Premium Mobility SaaS Interface

<p align="center">
  🌐 <b><a href="README.md">English</a></b> | <b><a href="README.vi.md">Tiếng Việt</a></b>
</p>

[![Vue 3](https://img.shields.io/badge/Vue-3.5-4FC08D?style=for-the-badge&logo=vuedotjs&logoColor=white)](https://vuejs.org/)
[![Vite](https://img.shields.io/badge/Vite-6.0.5-646CFF?style=for-the-badge&logo=vite&logoColor=white)](https://vitejs.dev/)
[![Shadcn Vue](https://img.shields.io/badge/Shadcn_Vue-Reka_UI-000000?style=for-the-badge&logo=radixui&logoColor=white)](https://www.shadcn-vue.com/)
[![Tailwind CSS](https://img.shields.io/badge/TailwindCSS-3.4.17-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)](https://tailwindcss.com/)
[![Pinia](https://img.shields.io/badge/Pinia-2.3.0-FFE57F?style=for-the-badge&logo=pinia&logoColor=black)](https://pinia.vuejs.org/)
[![Leaflet](https://img.shields.io/badge/Leaflet-1.9.4-199900?style=for-the-badge&logo=leaflet&logoColor=white)](https://leafletjs.com/)
[![Playwright](https://img.shields.io/badge/Playwright-E2E%20Tests%20(177%20Passed)-2EAD33?style=for-the-badge&logo=playwright&logoColor=white)](https://playwright.dev/)
[![Vitest](https://img.shields.io/badge/Vitest-Unit%20Tests%20(225%20Passed)-729B1B?style=for-the-badge&logo=vitest&logoColor=white)](https://vitest.dev/)

A modern, high-performance web frontend for the **VeloBus** multi-tenant bus ticketing and logistics platform. Built on **Vue 3.5 (Composition API)**, **TypeScript**, **Reka UI / Shadcn Vue**, **TanStack Table v9**, and **Tailwind CSS**, the interface translates rigorous enterprise business rules into the **Claude+ Warm Minimalist Enterprise Mobility** design system.

---

## 🎨 UI/UX Design System

The interface implements the **Claude+ Warm Minimalist Enterprise Mobility** design system, engineered for clarity, WCAG 2.1 AA dynamic contrast (&ge; 4.5:1), and data-dense mobility operations:
- **Design Primitives:** Reka UI & Shadcn Vue headless components, TanStack Table v9, Lucide Icons, and Vue Sonner toasts (100% migrated from legacy PrimeVue).
- **Theme Engine:** Runtime CSS variable customizer (`public/theme-init.js` + `useTheme.ts`) supporting Light/Dark mode, density modes, and brand color presets.
- **Typography:** `Be Vietnam Pro` / `Outfit` & `Geist Mono` with strict OpenType `font-variant-numeric: tabular-nums` for currency, countdown timers, and schedule matrices.

### Core Screen Architecture & Capabilities
The application delivers five mission-critical user interfaces across three portals:
1. **Customer 2-Deck Seat Map & Booking Flow:** 40-seat interactive matrix, 10-minute hold countdown, sticky VNPay checkout summary.
2. **Fintech Escrow Dashboard & Payout Management:** 4-balance ledger (`AVAILABLE`, `HOLDING`, `SETTLING`, `WITHDRAWN`), Vietcombank KYC, withdrawal audit trail.
3. **Platform Governance & VNPay Reconciliation Dashboard:** Real-time IPN discrepancy alerts, 2-tier commission engine, operator lifecycle controls.
4. **Fleet & Trip Schedule Management:** 30-minute turnaround buffer invariant guard, interactive vehicle scheduling drawer.
5. **Customer Digital Boarding Pass & E-Ticket:** HMAC-SHA256 encrypted QR Code verification and live trip status updates.

---

## 🏛️ Feature-Sliced Modular Structure

```
frontend/src/
├── app/
│   ├── layouts/
│   │   ├── CustomerLayout.vue             # Header 72px sticky, max-w container, Navy footer
│   │   ├── OperatorLayout.vue             # Partner Hub shell (Navy sidebar 256px / 76px)
│   │   ├── AdminLayout.vue                # Governance shell with emergency action triggers
│   │   └── AuthLayout.vue                 # Split-screen 45% Navy / 55% Form
│   └── router/index.js                    # Vue Router 4 route catalog
├── modules/
│   ├── auth/                              # Login, Register, Profile, Telegram link
│   ├── catalog-booking/                   # Search, 2-Deck SeatMap, Checkout, E-Tickets
│   ├── map/                               # Esri no-label basemap, 50km AEQD buffer, opaque mask, OSRM adapter
│   ├── partner/                           # Escrow Wallet, Fleet & Drivers, Trips, Profile
│   └── admin/                             # Platform KPI, Reconciliation, Operators, Users
└── shared/
    ├── api/httpClient.js                  # Axios instance with Bearer token interceptor
    ├── components/                        # SeatMap2Deck, map/ (LeafletMap, TripRouteMap, StationPickerMap), StatusBadge
    ├── composables/                       # useCountdown, useLayoutWidth
    └── stores/notificationStore.js        # Real-time notifications & Telegram linking
```

---

## 🚀 Key Portal Features

### 1. Customer Portal (`CustomerLayout`)
- **Interactive 2-Deck Seat Map:** Real-time visual representation of Lower Deck (`Tầng 1 - A01..A20`) and Upper Deck (`Tầng 2 - B01..B20`), 5 status colors, and zero-shift tabular pricing.
- **Vietnam-Focused Route Map (`TripRouteMap` + OSRM):** Leaflet map using Esri `World_Light_Gray_Base` (no-label), opaque neighboring-land mask, 50 km AEQD maritime buffer, independent Vietnamese labels for `QUẦN ĐẢO HOÀNG SA` & `QUẦN ĐẢO TRƯỜNG SA`, and OSRM road routing.
- **10-Minute Hold Countdown:** Client-side synchronized timer (`useCountdown.js`) with visual amber warnings under 2 minutes.
- **Digital Boarding Pass:** Perforated airline-style ticket with an `HMAC-SHA256` encrypted verification QR Code.

### 2. Operator Workspace (`OperatorLayout`)
- **4-Balance Escrow Ledger:** Instant tracking of `AVAILABLE`, `HOLDING_ESCROW`, `SETTLING`, and `WITHDRAWN` funds.
- **Fleet & Driver Roster:** Right-side Slide-over Drawer (520px) for rapid data entry and Firebase document upload.
- **Turnaround Buffer Validation:** Automatic frontend warning preventing trip creation if vehicle turnaround buffer (< 30m) is violated.

### 3. Admin Backoffice (`AdminLayout`)
- **Station Coordinate Picker (`StationPickerMap`):** Interactive Leaflet coordinate selector for bus station management (`AdminStationsView`).
- **VNPay IPN Reconciliation Discrepancy Alerts:** Prominent visual alerts for mismatch between gateway records and platform escrow.
- **Two-Tier Commission Setting:** Global platform default rate and individual operator contract overrides (5.0% vs 7.0%).
- **Invariant `ADMIN_CANNOT_LOCK_SELF`:** Safeguard disabling administrative self-demotion or account lockouts.

---

## 🧪 Testing Suite & Quality Verification

### Unit & Composable Tests (Vitest)
```bash
npm run test:unit
# Output: 225/225 tests passed across 19 test suites
```

### End-to-End & Visual Regression Tests (Playwright)
```bash
npm run test:e2e
# Output: 177/177 tests passed across Chromium, Mobile (375x667), Tablet (768x1024), Desktop (1440x900)
```

---

## 📦 Containerization & Production Build

The frontend is packaged using a multi-stage **Dockerfile** yielding an ultra-lightweight Nginx container (< 25MB):
- **Stage 1 (Builder):** Node 22 Alpine executes `npm ci && npm run build` (build completes in ~2.5s).
- **Stage 2 (Runtime):** Nginx 1.27 Alpine with Gzip compression, SPA fallback routing, and `/api/` reverse proxy pass.

```bash
# Build production bundle locally
npm run build

# Start preview server
npm run preview -- --port 4173
```
