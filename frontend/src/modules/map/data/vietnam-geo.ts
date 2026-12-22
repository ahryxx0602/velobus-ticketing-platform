/**
 * Verified Vietnam Display Extent & Maritime Buffer (EPSG:4326 - [lat, lng] for Leaflet).
 * Includes mainland Vietnam, Phu Quoc, Con Dao, Hoang Sa, and Truong Sa archipelagos.
 */
export const WORLD_OUTER_RING: [number, number][] = [
  [-90, -180],
  [90, -180],
  [90, 180],
  [-90, 180]
]

export const VIETNAM_DISPLAY_POLYGON: [number, number][] = [
  [23.5, 105.3],   // Lũng Cú - Hà Giang
  [22.9, 106.8],   // Cao Bằng - Lạng Sơn
  [21.6, 108.2],   // Móng Cái - Quảng Ninh
  [20.2, 108.8],   // Vịnh Bắc Bộ
  [17.8, 113.6],   // Vùng biển Hoàng Sa (Đông Bắc)
  [15.2, 113.6],   // Vùng biển Hoàng Sa (Đông Nam)
  [12.2, 117.2],   // Vùng biển Trường Sa (Đông Bắc)
  [7.2, 116.8],    // Vùng biển Trường Sa (Đông Nam)
  [6.6, 111.5],    // Thềm lục địa phía Nam
  [8.1, 104.4],    // Mũi Cà Mau
  [10.4, 103.7],   // Đảo Phú Quốc
  [11.0, 105.8],   // Tây Ninh - Đồng Tháp
  [12.3, 107.4],   // Bình Phước - Đắk Nông
  [14.8, 107.5],   // Kon Tum
  [16.7, 106.5],   // Quảng Trị
  [18.6, 105.0],   // Nghệ An - Hà Tĩnh
  [20.3, 104.4],   // Thanh Hóa - Sơn La
  [21.3, 103.1],   // Điện Biên
  [22.5, 102.0],   // A Pa Chải
  [23.5, 105.3]
]
