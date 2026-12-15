# VeloBus Ticketing Platform — Operations & Staging Runbook

> **Audience:** DevOps, SRE, Backend/Frontend On-Call Engineers, QA Staging Engineers  
> **Stack:** Java 21 + Spring Boot 3.5.16 | MySQL 8.4 LTS | Redis 7.2 | Vue 3.5 + Reka UI + Nginx Alpine

---

## 1. Production & Staging Deployment

### 1.1 Mandatory Environment Variables
Before launching `docker compose -f docker-compose.prod.yml up -d --build`, ensure `.env` (never committed) provides non-default values validated by `ProductionSecretsValidator`:

| Variable | Purpose | Requirement |
| :--- | :--- | :--- |
| `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD` | MySQL 8.4 credentials | Strong random secrets |
| `REDIS_PASSWORD` | Redis 7.2 AUTH password | Required in `prod` profile |
| `JWT_SECRET` | HS256/HS512 JWT signing key | Minimum 32 chars, high entropy |
| `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET` | VNPay Merchant & HMAC-SHA512 secret | Sandbox (Staging) or Live (Prod) |
| `QR_HMAC_SECRET` | HMAC-SHA256 E-Ticket QR signer | Independent from `JWT_SECRET` |
| `FIREBASE_ENABLED`, `FIREBASE_CREDENTIALS_BASE64` | FCM & Firebase Storage | Base64-encoded service account JSON |
| `TELEGRAM_ENABLED`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_WEBHOOK_SECRET` | Reconciliation alerts & `/ve` bot | Constant-time webhook verification |

### 1.2 Startup & Health Verification
```bash
# 1. Start full production stack
docker compose -f docker-compose.prod.yml up -d --build

# 2. Verify container health
docker compose -f docker-compose.prod.yml ps

# 3. Verify backend health probe (internal network or mapped port)
curl -fsS http://127.0.0.1:8080/internal/actuator/health

# 4. Run automated production smoke verification
bash scripts/prod-compose-smoke-test.sh
```

---

## 2. Database Migrations & Rollback

- Schema baseline and indexes are defined in `environment/init.sql` and tracked via `DatabaseSchemaMigrationConfig` in `schema_version_history`.
- **Pre-deploy checklist:**
  1. Take a logical backup before applying schema changes:
     ```bash
     mysqldump -h 127.0.0.1 -P 3307 -u ticket_user -p ticket_booking_db --single-transaction > backup_$(date +%Y%m%d_%H%M%S).sql
     ```
  2. Verify composite indexes on `trips` (`idx_trip_search`, `idx_trip_vehicle_time`) and `wallet_transactions` (`idx_wtx_booking_type`) exist after migration.
- **Rollback:** Stop backend container (`docker compose -f docker-compose.prod.yml stop ticket-backend`), restore snapshot or apply backward-compatible SQL revert, and start the previous image tag.

---

## 3. Incident Playbooks

### 3.1 Seat Hold Contention / Redis Failover
- **Symptom:** Elevated `SEAT_ALREADY_RESERVED` or Redis connection timeouts.
- **Safety Invariant:** Redis lock (`RedisSeatLockRepository`) is backed by MySQL `SELECT ... FOR UPDATE` (`BookingCommandServiceImpl`). Even if Redis restarts or evicts keys, InnoDB prevents double-booking.
- **Action:** Check Redis memory & client count (`redis-cli -a "$REDIS_PASSWORD" INFO clients memory`). Verify `SEAT_HOLD_TTL_MINUTES` in `system_settings` (default `10`).

### 3.2 Rate Limiting (`429 TOO_MANY_REQUESTS`)
- `ApiRateLimitFilter` protects `POST /api/v1/auth/login`, `POST /api/v1/auth/register`, and `POST /api/v1/public/upload` using Redis Lua counters (with bounded in-memory fallback).
- Nginx sets `X-Forwarded-For $remote_addr;` and Spring Boot uses `server.forward-headers-strategy: framework` so real client IPs are rate-limited rather than the proxy IP.
- **Action:** Inspect `429` logs (`[RATE LIMIT] Blocked ...`). If a corporate NAT IP is legitimately throttled, adjust `app.security.rate-limit.*` properties.

### 3.3 Escrow Settlement (`EscrowSettlementScheduler`)
- Runs on schedule to settle trips past `departure_time + ESCROW_SETTLEMENT_DELAY_HOURS` (default `2` hours).
- Each trip executes inside its own `TransactionTemplate` transaction, locking `OperatorWallet` (`FOR UPDATE`) before reading `wallet_transactions` (`TICKET_ESCROW_CREDIT` minus `REFUND_REVERSAL`) and atomically flipping `trips.settlement_status` from `UNSETTLED` to `SETTLED`.
- **Action:** If a trip fails settlement, inspect `EscrowSettlementScheduler` logs for `Failed to settle trip ID=...`. Other trips in the same batch are isolated and continue committing normally.

### 3.4 Unknown-Outcome Financial Recovery (Admin Refund / Operator Withdrawal)
- Frontend persists unresolved mutation locks in `sessionStorage` (`AdminBookingsView.vue`, `OperatorDashboardView.vue`) / `localStorage` (`AdminWithdrawalsView.vue`).
- **Action:** Do **not** blindly retry a timed-out refund or withdrawal. Use the UI verification action (`Kiểm tra lại trạng thái từ máy chủ`) or inspect `payments` / `withdrawal_requests` directly in MySQL before clearing the lock.

---

## 4. Secret Rotation (Firebase / JWT / VNPay)

1. **Firebase Service Account:**
   - Generate a new private key in Google Cloud Console → IAM & Admin → Service Accounts, and **revoke the old key**.
   - Encode the new JSON: `base64 -w 0 new-firebase-key.json` and update `FIREBASE_CREDENTIALS_BASE64` in production `.env`.
   - Restart backend (`docker compose -f docker-compose.prod.yml up -d ticket-backend`).
2. **JWT / QR Secrets:**
   - Rotating `JWT_SECRET` invalidates all active user sessions immediately (`401 UNAUTHORIZED`). Schedule during a maintenance window.

---

## 5. Staging Verification: Live VNPay IPN End-to-End

Because local CI/sandbox environments have no public HTTPS ingress or live VNPay merchant callbacks, **every release candidate must verify live VNPay Sandbox IPN on Staging** before production promotion:

1. **Prerequisites on Staging:**
   - Public HTTPS domain (e.g., `https://staging-api.velobus.vn`) pointing to Staging Nginx (`proxy_pass` to `ticket-backend:8080`).
   - Staging `.env` configured with valid VNPay Sandbox `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`, and `VNPAY_RETURN_URL=https://staging.velobus.vn/payment/vnpay-return`.
   - Configure VNPay Merchant Portal IPN URL to:
     `https://staging-api.velobus.vn/api/v1/payments/webhook/vnpay`

2. **Test Case 1 — Real Sandbox Checkout & Callback:**
   - Hold a seat as `ROLE_CUSTOMER`, initiate checkout (`POST /api/v1/payments/checkout`), complete payment on `https://sandbox.vnpayment.vn` using VNPay test NCB card.
   - Verify VNPay server invokes `GET /api/v1/payments/webhook/vnpay` and receives `{"RspCode":"00","Message":"Confirm Success"}`.
   - Verify booking status transitions `HELD -> CONFIRMED`, payment status is `SUCCESS`, E-Ticket QR email is queued/sent, and `wallet_transactions` receives a `TICKET_ESCROW_CREDIT` row.

3. **Test Case 2 — Signed IPN Idempotency & Tamper Rejection (CLI Check):**
   ```bash
   # Tampered signature must return RspCode 97 (Invalid Checksum)
   curl -fsS "https://staging-api.velobus.vn/api/v1/payments/webhook/vnpay?vnp_TxnRef=<PAYMENT_REF>&vnp_Amount=25000000&vnp_ResponseCode=00&vnp_TransactionStatus=00&vnp_SecureHash=invalid_hash"

   # Replaying the exact signed IPN URL from VNPay logs must return RspCode 02 (Order already confirmed)
   # without crediting operator_wallets.pending_settlement_balance a second time.
   ```

4. **Test Case 3 — Late Payment / Expired Hold Reconciliation:**
   - Simulate IPN for an `EXPIRED` hold: verify `payments.reconciliation_required = true`, Admin Dashboard alerts surface the transaction, and `POST /api/v1/admin/payments/{id}/reconcile` resolves it cleanly.
