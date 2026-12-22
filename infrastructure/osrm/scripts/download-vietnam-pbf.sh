#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OSRM_ROOT="$(dirname "$SCRIPT_DIR")"
DATA_DIR="${OSRM_ROOT}/data"
PBF_URL="${OSRM_PBF_URL:-https://download.geofabrik.de/asia/vietnam-latest.osm.pbf}"
OUT_FILE="${DATA_DIR}/vietnam-latest.osm.pbf"

mkdir -p "$DATA_DIR"

echo "[OSRM] Downloading Vietnam OSM extract from: $PBF_URL"
curl -fL --retry 3 --progress-bar "$PBF_URL" -o "${OUT_FILE}.tmp"
mv "${OUT_FILE}.tmp" "$OUT_FILE"

SIZE_BYTES=$(wc -c < "$OUT_FILE")
echo "[OSRM] Downloaded $OUT_FILE (${SIZE_BYTES} bytes)"
date -u +"%Y-%m-%dT%H:%M:%SZ" > "${DATA_DIR}/DATASET_DOWNLOADED_AT.txt"
