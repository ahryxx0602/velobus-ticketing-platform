#!/usr/bin/env bash
set -euo pipefail

PORT="${OSRM_PORT:-5000}"
URL="http://127.0.0.1:${PORT}/route/v1/driving/106.8141,10.8794;108.4452,11.9267?overview=false"

RESP="$(curl -fsS --max-time 5 "$URL")"
if echo "$RESP" | grep -q '"code":"Ok"'; then
  echo "[OSRM OK] Healthy response from $URL"
  exit 0
fi

echo "[OSRM FAIL] Unexpected response: $RESP"
exit 1
