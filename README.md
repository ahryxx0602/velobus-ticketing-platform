# 🎫 VeloBus — High-Concurrency Ticket Booking & Mobility Platform

<p align="center">
  🌐 <b><a href="README.md">English</a></b> | <b><a href="README.vi.md">Tiếng Việt</a></b>
</p>

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.16-6DB33F?style=for-the-badge&logo=spring-boot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Vue 3](https://img.shields.io/badge/Vue-3.5.47-4FC08D?style=for-the-badge&logo=vuedotjs&logoColor=white)](https://vuejs.org/)
[![Shadcn Vue](https://img.shields.io/badge/Shadcn_Vue-Reka_UI-000000?style=for-the-badge&logo=radixui&logoColor=white)](https://www.shadcn-vue.com/)
[![Tailwind CSS](https://img.shields.io/badge/TailwindCSS-3.4.17-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)](https://tailwindcss.com/)
[![MySQL](https://img.shields.io/badge/MySQL-8.4%20LTS-4479A1?style=for-the-badge&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![Redis](https://img.shields.io/badge/Redis-7.2-DC382D?style=for-the-badge&logo=redis&logoColor=white)](https://redis.io/)
[![Leaflet](https://img.shields.io/badge/Leaflet-1.9.4-199900?style=for-the-badge&logo=leaflet&logoColor=white)](https://leafletjs.com/)
[![OSRM](https://img.shields.io/badge/OSRM-Self--Hosted_Routing-0F766E?style=for-the-badge)](infrastructure/osrm/docker-compose.yml)
[![CI Pipeline](https://img.shields.io/badge/CI%2FCD-GitHub_Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)](.github/workflows/ci.yml)
[![Tests](https://img.shields.io/badge/Tests-720%2B%20Passed-success?style=for-the-badge&logo=junit5&logoColor=white)]()

An enterprise-grade, high-concurrency multi-tenant ticket booking and fleet mobility marketplace built with **Hexagonal / Clean Architecture**, **Domain-Driven Design (DDD)**, and **Modern Modular Monolith** patterns. 

Inspired by real-world mobility leaders such as **Vexere** and **Shopee**, the platform resolves mission-critical distributed systems challenges: **sub-20ms catalog caching, zero-overbooking seat concurrency via Redisson & DB constraints, idempotent VNPay payments, automated bus operator escrow settlement, and rich multi-portal frontend experiences**.

---

## 📑 Dedicated Architecture Documentation

For granular technical specifications, please consult the sub-system documentation:
- ⚙️ **[Backend Core Documentation](backend/README.md) ([Tiếng Việt](backend/README.vi.md)):** Domain-Driven Design, 6 Bounded Contexts (+ Shared Kernel & Bootstrap), 33 Maven Modules, Redisson Locks, Virtual Threads, and FSM.
- 🖥️ **[Frontend Interface Documentation](frontend/README.md) ([Tiếng Việt](frontend/README.vi.md)):** Vue 3.5, TypeScript, Reka UI, Shadcn Vue, Tailwind CSS, Claude+ Warm Minimalist Enterprise Mobility Design System, 3 Portals, and Playwright E2E suites.
- 🛠️ **[Operations & Staging Runbook](docs/RUNBOOK.md):** Production deployment, secret rotation, DB/Redis recovery, Escrow troubleshooting, and Staging live VNPay IPN verification.

---

## 🏛️ Monorepo System Architecture

```
velobus-ticketing-platform/
├── backend/                               # Spring Boot 3.5.16 + Java 21 Distributed Core
│   ├── shared-kernel/                     # Core Value Objects, Domain Exceptions, Common Types
│   ├── context-identity/                  # Auth, JWT, RBAC, User Management
│   ├── context-catalog/                   # Stations, Routes, Trips, Caching Layer
│   ├── context-booking/                   # Redisson Distributed Locks, Booking FSM
│   ├── context-payment/                   # VNPay HMAC-SHA512 Gateway, Idempotent IPN
│   ├── context-notification/              # FCM Push, Telegram Bot, Firebase Storage
│   ├── context-partner/                   # Bus Operators, Fleet & Driver Roster, Escrow
│   └── ticket-start/                      # Application Bootstrap & Monolith Assembly
│
├── frontend/                              # Vue 3 + Reka UI + Shadcn Vue + Tailwind CSS
│   ├── src/app/                           # Layouts (Customer, Operator, Admin, Auth) & Router
│   ├── src/modules/auth/                  # Authentication & Profile Management
│   ├── src/modules/catalog-booking/       # Search, 2-Deck SeatMap, Checkout, E-Tickets
│   ├── src/modules/map/                   # Vietnam-focused Leaflet layers, GeoJSON mask & OSRM adapter
│   ├── src/modules/partner/               # Escrow Wallet, Fleet Roster, Trip Scheduling
│   ├── src/modules/admin/                 # KPI Dashboard, Reconciliation Alerts, Backoffice
│   └── src/shared/                        # HTTP Client, Design System Kit, Map Components, Composables
│
├── infrastructure/osrm/                   # Self-hosted OSRM Vietnam road routing (port 5000)
├── environment/                           # Database init scripts, stress test scripts, seeds
├── scripts/                               # Developer automation, lifecycle & smoke-test scripts
├── docs/                                  # Comprehensive architectural & UI/UX specifications
├── Makefile                               # Unified Developer CLI entry point (Dev, Docker, OSRM)
├── docker-compose.dev.yml                 # Hybrid Dev Infrastructure (MySQL & Redis on 127.0.0.1)
├── docker-compose.yml                     # Full-stack Docker Integration orchestration
├── docker-compose.prod.yml                # Production full-stack deployment
└── .github/workflows/ci.yml               # Automated CI/CD & Secret Scanning Pipeline
```

---

## 🎨 UI/UX Design System — Claude+ Warm Minimalist Enterprise Mobility

VeloBus features the **Claude+ Warm Minimalist Enterprise Mobility** design system, tailored for high-density transport, ticketing operations, and fintech escrow transparency:
- **Design Tokens:** Warm Minimalist Palette (`--primary: 221.2 83.2% 53.3%`, `--background: 0 0% 100%`, `--foreground: 222.2 84% 4.9%`, Semantic Accents, Dynamic Contrast Ratio &ge; 4.5:1).
- **Component Primitives:** Reka UI & Shadcn Vue headless architecture, TanStack Vue Table for high-density data tables, Lucide Icons, and Sonner toast system.
- **Typography:** Outfit (Display & Headings) and Geist Mono (Tabular Data & Timestamps) with strict OpenType `tabular-nums` formatting to prevent layout jitter during real-time updates.
- **Theming:** Runtime Canonical & Effective theme customizer supporting brand presets (`claude-warm`, `emerald`, `sapphire`, `sunset`) and dark mode with persistent user preferences.

| Screen Key | Portal & Screen Title | Key Engineering Highlight |
| :--- | :--- | :--- |
| `seat-map` | **Customer: 2-Deck Seat Map** | 40-seat matrix, 10-minute hold countdown, sticky VNPay summary, zero-synthetic mutations. |
| `operator-escrow` | **Operator: Fintech Escrow Dashboard** | 4 balances (`AVAILABLE`, `PENDING`, `LOCKED`, `DEBT`), immutable audit ledger, bank context isolation. |
| `operator-trips` | **Operator: Trip Scheduling & Listing** | Direct integration with `GET & POST /api/v1/partners/trips`, Turnaround Buffer (&ge; 30m) invariant guard. |
| `admin-reconciliation` | **Admin: Governance & VNPay Reconciliation** | Real-time IPN discrepancy alert, 2-tier commission, Audit Trail. |
| `admin-withdrawals` | **Admin: Escrow Payout Governance** | Single-admin approval with pessimistic locking, backend withdrawal idempotency, Unknown Outcome Guard (`velobus_unknown_wdr_`), masked bank account PII. |
| `operator-fleet` | **Operator: Fleet & Schedules** | Turnaround Buffer guard, vehicle geometry & registration validation (1-100 seats). |
| `digital-ticket` | **Customer: Digital E-Ticket** | Airline-style perforated ticket, HMAC-SHA256 encrypted QR Code. |

---

## 🔒 Key Engineering & Concurrency Invariants

1. **Zero Overbooking via Defense-in-Depth:**
   - Distributed Lock: Redis owner-token lease lock (`SETNX` + TTL + Lua CAS release) on `lock:trip:{tripId}:seat:{seatNumber}`.
   - Database Safeguard: MySQL `seats` unique constraint `uq_trip_seat (trip_id, seat_number)` paired with InnoDB pessimistic row locking (`SELECT ... FOR UPDATE`) on physical seat records.
2. **Turnaround Buffer (30 Minutes):**
   - Mandatory minimum 30-minute interval between consecutive trips for the same vehicle or driver to prevent fatigue and operational clashes.
3. **Fail-Closed Security & Tenant Isolation:**
   - All partner operations enforce `findByIdAndOperatorId(id, operator.getId())` to eliminate Insecure Direct Object References (IDOR).
   - Administrative and partner actions resolve identity strictly via `IdentityPort` from the authenticated `Principal` with zero numeric fallback defaults; Bearer JWT sessions are paired with strict CSP/XSS protections.
4. **Idempotent Financial Settlement & Withdrawal Safety:**
   - VNPay IPN handler performs strict checksum validation (HMAC-SHA512), amount verification, and state transition idempotency.
   - Partner withdrawal creation enforces `Idempotency-Key` validation (`withdrawal_requests.idempotency_key` unique constraint) under pessimistic wallet locking, and `OperatorWallet` fails fast on locked-balance invariant violations.
   - Admin withdrawal mutations persist recovery context before network dispatch; network errors surface Unknown Outcome Alerts with read-only server verification.
5. **Real MySQL Concurrency Verification:**
   - Real database integration tests (`RealMySqlWithdrawalConcurrencyIT.java`) verify InnoDB row locking, Spring `@Transactional` proxy boundaries, and `@Version` optimistic locking under concurrent thread pools.

---

## 🧪 Comprehensive Automated Testing & Verification Metrics

The repository enforces end-to-end quality and mathematical rigor with multi-layered verification:

```
========================================================================================
VeloBus Automated Quality Ledger — Current Mainline Baseline
========================================================================================
Layer 1: Backend Monorepo Tests (JUnit 5 / Real MySQL 8.4 / Redis 7.2 / Spring Boot 3.5.16)
  - Monorepo Reactor Modules:          33 Modules (100% BUILD SUCCESS)
  - Unit & Controller Tests (mvn test): 322 Passed, 0 Failed, 0 Skipped
  - Core ticket-start Unit Suites:     54 Passed, 0 Failed, 0 Skipped
  - Mandatory Real Infrastructure Suites (Real MySQL 8.4 & Redis 7.2):
      • RealMySqlConcurrencyAndTransactionIT:   6 Passed, 0 Skipped
      • RealMySqlWithdrawalConcurrencyIT:      5 Passed, 0 Skipped (InnoDB deadlock 1213 safe)
      • RealRedisAndMySqlIdempotencyIT:       14 Passed, 0 Skipped
      • GateB53CapabilityIT:                   7 Passed, 0 Skipped
      • Integration Total:                    32 Passed, 0 Skipped (100% GREEN)

Layer 2: Frontend Unit & Static Verification (Vue 3.5 / TypeScript / Vitest / Happy-DOM)
  - Unit Test Suites:                  19 Passed / 19 Total (100% GREEN)
  - Total Unit Tests:                  227 Passed, 0 Failed, 0 Skipped
  - Type-Check (vue-tsc --noEmit):      0 Errors (Strict TypeScript)
  - Design System AST Linter:          0 Violations across 24 migrated views
  - Production Bundle (vite build):    SUCCESS (167.37 kB index chunk, gzipped 56.59 kB)

Layer 3: Real Fullstack E2E (Playwright against real Spring Boot, MySQL & Redis)
  - Fullstack Journey:                 1 Passed / 1 Test (9 verification steps)
  - Verified Flows: Fixed-expiry token sync, RBAC denial, real DB seat hold, VNPay redirect

Layer 4: Mocked Playwright E2E (Contract & Edge-case Regression)
  - Executed Tests:                    177 Executed
  - Passing Tests:                     177 Passed
  - Residual Failures:                 0 Failed
  - Skipped:                           0 Skipped

Layer 5: Security & Supply-Chain Gate (scripts/run-security-scans.sh)
  - OSV-Scanner (259 Maven + 311 NPM): 0 unmitigated vulnerabilities
  - TruffleHog Git History Scan:       0 verified secrets
========================================================================================
```

### Verification Commands
```bash
# Backend clean build and regression verification
mvn clean verify -B -f backend/pom.xml

# Frontend static and unit regression checks
cd frontend && npm ci
cd frontend && npm run type-check
cd frontend && npm run test:unit
cd frontend && node scripts/lint-design-system.js
cd frontend && npm run build

# Real Fullstack E2E against running Spring Boot (8080), MySQL (3307), Redis (6379), Preview (4173)
cd frontend && npm run test:e2e:fullstack
```

---

## ⚡ Hybrid Development Environment (Recommended Daily Workflow)

For daily engineering on **WSL2 Ubuntu**, VeloBus uses a **Hybrid Development Environment**:
- **Infrastructure in Docker (`docker-compose.dev.yml`):** Only `ticket-mysql` (`127.0.0.1:3307`) and `ticket-redis` (`127.0.0.1:6379`) run in containers with persistent volumes (`mysql_dev_data`, `redis_dev_data`).
- **Frontend Local Runtime:** Vite Dev Server (`http://127.0.0.1:5173`) with instant Vue 3 + Tailwind HMR and `/api` reverse proxy to `http://127.0.0.1:8080`.
- **Backend Local Runtime:** Java 21 + Spring Boot (`http://127.0.0.1:8080`, profile `dev`) with **Spring Boot DevTools** + **Multi-Module Reactor Workspace Classpath** (`*/target/classes` across all 26 modules) + **Automatic Incremental Compiler Watcher** (`mvn compile -pl <changed-module> -am -T 1C`). No Docker image rebuild or `mvn install` is required when editing Java or Vue source files.

### 1. First-Time Setup & Prerequisite Check
```bash
# Check JDK 21, Maven, Node 22+, Docker Compose V2, and WSL2 native filesystem
make doctor

# Initialize .env from .env.example, install frontend dependencies, and compile backend reactor
make setup
```

### 2. Daily Development Startup & Auto-Reload
```bash
# Start MySQL & Redis (Docker) + Backend (Local DevTools + Auto-Compiler) + Frontend (Vite HMR)
make dev
```
- **Alternatively, run components separately or with an IDE (IntelliJ / VS Code):**
  - `make infra` — Start MySQL (`127.0.0.1:3307`), Redis (`127.0.0.1:6379`), and OSRM (`127.0.0.1:5000` if dataset is prepared).
  - `make backend` — Start local Backend with multi-module auto-compile watcher (or run `com.ticket.TicketApplication` directly in your IDE; `make dev` automatically detects and reuses an IDE-managed Backend on port `8080`, or set `DEBUG=true make backend` for JDWP on `127.0.0.1:5005`).
  - `make frontend` — Start local Vite Dev Server (`127.0.0.1:5173`).
- **Verifying Auto-Reload:**
  - Edit any `.vue` / `.js` / Tailwind file in `frontend/src/` $\to$ Vite HMR updates instantly without rebuilding Docker.
  - Edit any `.java` / `.yml` file in `ticket-start` or any dependent module (`context-catalog`, `context-booking`, etc.) $\to$ the background watcher incrementally compiles the changed module (`~1s`) and Spring Boot DevTools restarts the context (`~2.6s`).
- **Stopping Safely:**
  - `make stop` — Gracefully terminates local Backend, Watcher, and Frontend processes by verified PID (never kills unrelated Java/Node processes and preserves database volumes).
  - `make infra-stop` — Stops `ticket-mysql`, `ticket-redis`, and `velobus-osrm` containers while preserving persistent volumes.

### 3. Unified Makefile Command Reference

| Command | Description |
| :--- | :--- |
| `make help` | Display all available developer commands |
| `make doctor` | Validate prerequisites (JDK 21, Maven, Node, Docker Compose V2, WSL2 path) |
| `make setup` | Initialize `.env`, install npm dependencies, and compile Maven reactor |
| `make infra` | Start MySQL, Redis, and OSRM (if prepared) in Docker and wait for healthchecks |
| `make infra-stop` | Stop MySQL, Redis, and OSRM containers (preserves volumes) |
| `make infra-status` | Show status of development infrastructure and OSRM containers |
| `make osrm-prepare` | Download and preprocess Vietnam OSM data for local OSRM (`infrastructure/osrm/`) |
| `make osrm-up` | Start standalone local OSRM container on port `5000` |
| `make osrm-stop` | Stop local OSRM container |
| `make dev` | Start full Hybrid Development Environment (Infra + Backend + Vite HMR) |
| `make backend` | Start local Spring Boot Backend + Multi-Module Auto-Compile Watcher |
| `make frontend` | Start local Vite Dev Server with HMR |
| `make stop` | Stop local development application processes safely |
| `make logs` | Stream logs from MySQL and Redis containers |
| `make smoke-test` | Run end-to-end health & proxy verification against running services |
| `make test` | Run all Backend and Frontend automated tests |
| `make test-backend` | Run Backend Maven unit & integration tests |
| `make test-frontend` | Run Frontend Vitest unit tests |
| `make build` | Build Docker images for Backend and Frontend |
| `make integration` | Launch all 4 containers in Full Docker Integration mode (`docker-compose.yml`) |
| `make prod` | Launch hardened Production containers (`docker-compose.prod.yml`) |
| `make clean` | Clean Maven `target/` and Frontend `dist/` build artifacts safely |
| `make reset-db` | Reset development database volume with interactive `[y/N]` confirmation |

---

## 🚀 Full-Stack Docker Integration & Production Deployment

To test the containerized integration environment (all 4 containers in Docker) or build immutable Production images:

```bash
# Full Docker Integration Environment (MySQL + Redis + Backend JAR + Frontend Nginx)
make integration

# Verify deployment health and API proxy
make smoke-test
```

### Access Endpoints
- **Frontend Web Application:** [http://127.0.0.1:5173](http://127.0.0.1:5173) (or `http://localhost:80` in prod mode)
- **Backend REST API:** [http://127.0.0.1:8080](http://127.0.0.1:8080)
- **Swagger / OpenAPI Documentation:** [http://127.0.0.1:8080/swagger-ui.html](http://127.0.0.1:8080/swagger-ui.html)
- **Actuator Health Probe:** [http://127.0.0.1:8080/actuator/health](http://127.0.0.1:8080/actuator/health)
- **MySQL Database:** `127.0.0.1:3307` (`ticket_booking_db`)
- **Redis Cache:** `127.0.0.1:6379`

### Default Seed Accounts (Development Profile Only)
- **Super Admin:** `admin` / `admin_dev_password`
- **Bus Operator:** `operator1` / `operator_dev_password`
- **Customer:** `customer1` / `customer_dev_password`

### Troubleshooting Common Issues
- **Port `8080` or `5173` already in use:** If `ticket-backend` or `ticket-frontend` Docker containers are still running from full-docker mode, `make infra` or `make dev` automatically removes the orphan application containers. To check manually, run `ss -ltnp | grep -E "8080|5173"`.
- **MySQL Port `3306` vs `3307`:** Host port `3307` is used by default (`ADR-01`) to avoid colliding with a Windows host MySQL service on WSL2. Override `MYSQL_PORT` in `.env` if needed.
- **Slow File Watching on WSL2:** Always keep the repository inside the Linux native filesystem (`/home/<user>/...`) rather than `/mnt/c/...` (`make doctor` verifies this automatically).

---

## 🏁 Release Candidate Status & Decision

```
DECISION: FEATURE COMPLETE — READY FOR RELEASE PULL REQUEST, VERIFICATION PENDING
PROPOSED RELEASE VERSION: v1.0.0-rc.1
```

- **Feature Freeze & Design Preservation:** All 18 registered business views migrated to the Claude+ Warm Minimalist Enterprise Mobility Design System (Reka UI, Tailwind CSS, TanStack Table). Complete removal of PrimeVue legacy dependencies (`package.json`, `main.js`, and build bundles).
- **Residual Integration Corrections:**
  - `PartnerCatalogPortAdapter`: Rejects unsupported `TripStatus` values with fail-closed `BusinessException` (`INVALID_TRIP_STATUS`).
  - `OperatorTripsView`: Removed payload fallbacks and synthetic statuses; strictly validates canonical `PartnerTripResponse` and pagination metadata.
  - Concurrency Suite Hardening: Handled Spring `ConcurrencyFailureException` and MySQL InnoDB Deadlock 1213 under high-concurrency race conditions. Added rollback verification test.
  - CI Workflow Assertions: Added strict grep check asserting 0 skipped tests across all 4 mandatory integration suites.
- **External Integration Limitations & Operational Boundaries:**
  - **VNPay Sandbox IPN:** Testing live IPN callback requires a public HTTPS tunnel (e.g. Cloudflare Tunnel or Ngrok) bound to the staging environment, as localhost IPN URLs cannot receive external bank webhooks.
  - **Firebase Storage:** File upload validation in local CI uses mocked endpoints; live Google Cloud credential binding is provisioned in cloud deployment environments.
- **Visual Evidence:** 16 canonical release screenshots captured and cataloged in [docs/frontend-v2/screenshots-final-release/README.md](docs/frontend-v2/screenshots-final-release/README.md).

---

## 📄 License & Authors

- **Author:** Phan Van Thanh (Software Engineering)
- **Repository:** [ahryxx0602/velobus-ticketing-platform](https://github.com/ahryxx0602/velobus-ticketing-platform)
- **License:** MIT License — Open for architectural review, portfolio inspection, and enterprise adaptation.
