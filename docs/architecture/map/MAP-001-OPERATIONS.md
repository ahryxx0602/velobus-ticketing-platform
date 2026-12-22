# MAP-001 — Hướng Dẫn Vận Hành Self-Hosted OSRM Docker (`infrastructure/osrm`)

> **Phạm vi:** Triển khai, cập nhật dữ liệu OSM Việt Nam, giám sát sức khỏe và khắc phục sự cố dịch vụ định tuyến `velobus-osrm` độc lập hoàn toàn với Spring Boot.

---

## 1. Kiến trúc & Yêu cầu Tài nguyên
- **Image:** `ghcr.io/project-osrm/osrm-backend:v5.27.1` (thuật toán `MLD`).
- **Tài nguyên tối thiểu:** RAM `512MB` (khuyến nghị limit `2GB` cho `osrm-extract` & `osrm-routed`), Dung lượng đĩa `~1.5 GB` cho PBF + file `.osrm*`.
- **Cổng mặc định:** `5000` (`http://127.0.0.1:5000`).

---

## 2. Quy trình Khởi tạo Lần Đầu

```bash
cd infrastructure/osrm
cp .env.example .env

# 1. Tải bản đồ OpenStreetMap Việt Nam từ Geofabrik (~100MB+)
./scripts/download-vietnam-pbf.sh

# 2. Tiền xử lý MLD (osrm-extract -> osrm-partition -> osrm-customize)
./scripts/prepare-osrm.sh

# 3. Khởi động container velobus-osrm
./scripts/start-osrm.sh

# 4. Kiểm tra sức khỏe (HCM -> Đà Lạt)
./scripts/healthcheck.sh
```

### Kết nối Frontend với OSRM Self-Hosted
Trong `frontend/.env.local` (hoặc biến môi trường build production):
```env
VITE_ENABLE_OSRM_ROUTING=true
VITE_OSRM_BASE_URL=http://127.0.0.1:5000
VITE_OSRM_DATASET_VERSION=vietnam-osm-202612
```
*(Nếu dùng Nginx reverse proxy ở Production HTTPS, cấu hình proxy `/osrm/` → `http://velobus-osrm:5000/` và đặt `VITE_OSRM_BASE_URL=/osrm` để tránh Mixed Content & CORS).*

---

## 3. Vận hành & Bảo trì
- **Dừng dịch vụ:** `cd infrastructure/osrm && docker compose down`
- **Xem log:** `docker logs -f velobus-osrm`
- **Cập nhật dữ liệu bản đồ mới:**
  1. Chạy `./scripts/download-vietnam-pbf.sh` và `./scripts/prepare-osrm.sh`.
  2. Restart `docker compose up -d --force-recreate`.
  3. Tăng giá trị `VITE_OSRM_DATASET_VERSION` ở Frontend để tự động vô hiệu hóa cache cũ trong `RouteCache`.
- **Xử lý sự cố & Rollback:**
  - Nếu `velobus-osrm` ngưng hoạt động, Frontend (`TripRouteMap.vue`) sẽ tự động hiển thị cảnh báo và chuyển về đường nối ước tính trực quan — **không** làm gián đoạn luồng chọn ghế hoặc thanh toán.
