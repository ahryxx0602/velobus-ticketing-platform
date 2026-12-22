#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OSRM_ROOT="$(dirname "$SCRIPT_DIR")"

if [[ ! -f "${OSRM_ROOT}/data/vietnam-latest.osrm" ]]; then
  echo "[OSRM ERROR] Preprocessed dataset /data/vietnam-latest.osrm not found."
  echo "Run: ./scripts/download-vietnam-pbf.sh && ./scripts/prepare-osrm.sh"
  exit 1
fi

cd "$OSRM_ROOT"
docker compose up -d
echo "[OSRM] Started velobus-osrm on port ${OSRM_PORT:-5000}."
