#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OSRM_ROOT="$(dirname "$SCRIPT_DIR")"
DATA_DIR="${OSRM_ROOT}/data"
IMAGE_TAG="ghcr.io/project-osrm/osrm-backend:${OSRM_IMAGE_VERSION:-v5.27.1}"
PBF_FILE="${DATA_DIR}/vietnam-latest.osm.pbf"

if [[ ! -f "$PBF_FILE" ]]; then
  echo "[OSRM ERROR] Missing $PBF_FILE. Run ./scripts/download-vietnam-pbf.sh first."
  exit 1
fi

echo "[OSRM] Step 1/3: osrm-extract (car.lua)..."
docker run --rm -t -v "${DATA_DIR}:/data" "$IMAGE_TAG" \
  osrm-extract -p /opt/car.lua /data/vietnam-latest.osm.pbf

echo "[OSRM] Step 2/3: osrm-partition (MLD)..."
docker run --rm -t -v "${DATA_DIR}:/data" "$IMAGE_TAG" \
  osrm-partition /data/vietnam-latest.osrm

echo "[OSRM] Step 3/3: osrm-customize (MLD)..."
docker run --rm -t -v "${DATA_DIR}:/data" "$IMAGE_TAG" \
  osrm-customize /data/vietnam-latest.osrm

echo "[OSRM] Dataset preprocessing completed successfully."
