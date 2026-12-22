#!/usr/bin/env python3
"""
VeloBus Realistic Seed Generator
Sinh dữ liệu thực tế, đồng bộ toàn vẹn tài chính (Escrow/Settlement/Withdrawal),
ghế ngồi (Seats/BookingItems), thanh toán VNPay và thông báo cho môi trường test.
"""
import os
import random
from datetime import datetime, timedelta
from decimal import Decimal, ROUND_HALF_UP

random.seed(20261222)

BASE_NOW = datetime.now().replace(second=0, microsecond=0)

# Giữ nguyên hash BCrypt hiện có của 3 tài khoản gốc trong DB
HASH_ADMIN = "$2a$10$2TSNb/fzmiVrtAz.QhexWubnMCWaQqcZWH9vQQqKJLSCki6HWP2h."
HASH_CUSTOMER = "$2a$10$.poAPfl8ZPRcRWmXCtUeMu4IaFHAqNGGBifNru53bITvDIciZ4gIW"
HASH_OPERATOR = "$2a$10$FjnsV6zECSgxryf1CA9p2.qwWbWSca7z/v64UaGyA6fP2rJYmpVBy"


def sql_str(val):
    if val is None:
        return "NULL"
    s = str(val).replace("\\", "\\\\").replace("'", "''")
    return f"'{s}'"


def sql_dt(dt):
    if dt is None:
        return "NULL"
    return f"'{dt.strftime('%Y-%m-%d %H:%M:%S')}'"


def main():
    lines = []
    lines.append("-- VeloBus Realistic Test Data (Generated)")
    lines.append("SET NAMES utf8mb4;")
    lines.append("SET autocommit = 0;")
    lines.append("SET FOREIGN_KEY_CHECKS = 0;")
    lines.append("")

    # 1. Clean test data while keeping system_roles, system_settings, schema_version_history, telegram_account_links
    tables_to_clean = [
        "wallet_transactions",
        "withdrawal_requests",
        "operator_wallets",
        "banners",
        "drivers",
        "booking_items",
        "payments",
        "bookings",
        "seats",
        "trips",
        "vehicles",
        "bus_operators",
        "stations",
        "notifications",
        "admin_audit_logs",
    ]
    for tbl in tables_to_clean:
        lines.append(f"TRUNCATE TABLE {tbl};")
    lines.append("DELETE FROM users WHERE id > 3;")
    lines.append("ALTER TABLE users AUTO_INCREMENT = 4;")
    lines.append("SET FOREIGN_KEY_CHECKS = 1;")
    lines.append("")

    # 2. Users: 1..3 đã có sẵn; thêm admin1 (id 4), customer2 (id 5), 5 operator (id 6..10) và 30 customer Việt Nam (id 11..40)
    operator_users = [
        (6, "operator2", "dieuhanh@thanhbuoi.com.vn", "Lê Đức Thành", "0913888222"),
        (7, "operator3", "contact@kumhosamco.com.vn", "Trần Quốc Bảo", "0908333444"),
        (8, "operator4", "support@hoanglongasia.com", "Nguyễn Hoàng Long", "0912777555"),
        (9, "operator5", "cskh@saovietbus.vn", "Phạm Minh Tuấn", "0983666999"),
        (10, "operator6", "info@minhquocbus.vn", "Võ Minh Quốc", "0935111888"),
    ]

    vn_customers = [
        ("nguyenvanan", "an.nguyen@gmail.com", "Nguyễn Văn An", "0903123456"),
        ("tranthibich", "bich.tran@gmail.com", "Trần Thị Bích", "0918234567"),
        ("lehoangnam", "nam.le@gmail.com", "Lê Hoàng Nam", "0987345678"),
        ("phamminhchau", "chau.pham@gmail.com", "Phạm Minh Châu", "0934456789"),
        ("hoangthuyduong", "duong.hoang@gmail.com", "Hoàng Thùy Dương", "0975567890"),
        ("vuduchuy", "huy.vu@gmail.com", "Vũ Đức Huy", "0909678901"),
        ("dangthimai", "mai.dang@gmail.com", "Đặng Thị Mai", "0912789012"),
        ("buiminhquan", "quan.bui@gmail.com", "Bùi Minh Quân", "0988890123"),
        ("dongoctram", "tram.do@gmail.com", "Đỗ Ngọc Trâm", "0356901234"),
        ("ngotuananh", "tuananh.ngo@gmail.com", "Ngô Tuấn Anh", "0778012345"),
        ("duongquangvinh", "vinh.duong@gmail.com", "Dương Quang Vinh", "0869123450"),
        ("lythithao", "thao.ly@gmail.com", "Lý Thị Thảo", "0904223344"),
        ("huynhtanphat", "phat.huynh@gmail.com", "Huỳnh Tấn Phát", "0919334455"),
        ("truongmyhanh", "hanh.truong@gmail.com", "Trương Mỹ Hạnh", "0977445566"),
        ("vokhoanguyen", "nguyen.vo@gmail.com", "Võ Khoa Nguyên", "0938556677"),
        ("dinhbaochau", "baochau.dinh@gmail.com", "Đinh Bảo Châu", "0966667788"),
        ("phanquocviet", "viet.phan@gmail.com", "Phan Quốc Việt", "0905778899"),
        ("lamngochuyen", "huyen.lam@gmail.com", "Lâm Ngọc Huyền", "0914889900"),
        ("trinhcongminh", "minh.trinh@gmail.com", "Trịnh Công Minh", "0982990011"),
        ("maithanhha", "ha.mai@gmail.com", "Mai Thanh Hà", "0383112233"),
        ("caotruonggiang", "giang.cao@gmail.com", "Cao Trường Giang", "0704223344"),
        ("tonthuytrang", "trang.ton@gmail.com", "Tôn Thùy Trang", "0855334455"),
        ("chuvanhung", "hung.chu@gmail.com", "Chu Văn Hùng", "0907445566"),
        ("luongthilan", "lan.luong@gmail.com", "Lương Thị Lan", "0916556677"),
        ("nguyenhuuthinh", "thinh.nguyen@gmail.com", "Nguyễn Hữu Thịnh", "0979667788"),
        ("tranquocdat", "dat.tran@gmail.com", "Trần Quốc Đạt", "0933778899"),
        ("lephuonglinh", "linh.le@gmail.com", "Lê Phương Linh", "0964889900"),
        ("phamtiendung", "dung.pham@gmail.com", "Phạm Tiến Dũng", "0902990011"),
        ("hoangngocanh", "anh.hoang@gmail.com", "Hoàng Ngọc Ánh", "0915102030"),
        ("vuthanhson", "son.vu@gmail.com", "Vũ Thanh Sơn", "0986203040"),
        ("dangkhanhvy", "vy.dang@gmail.com", "Đặng Khánh Vy", "0367304050"),
        ("buithikimngan", "ngan.bui@gmail.com", "Bùi Thị Kim Ngân", "0798405060"),
    ]

    lines.append("-- Đảm bảo 3 tài khoản gốc chuẩn thông tin")
    lines.append(
        "UPDATE users SET full_name = 'Quản Trị Viên Hệ Thống', phone = '0901000001', status = 'ACTIVE', role = 'ROLE_ADMIN' WHERE id = 1;"
    )
    lines.append(
        "UPDATE users SET full_name = 'Nguyễn Minh Khang', phone = '0901234567', status = 'ACTIVE', role = 'ROLE_CUSTOMER' WHERE id = 2;"
    )
    lines.append(
        "UPDATE users SET full_name = 'Trần Văn Phương (FUTA)', phone = '19006067', status = 'ACTIVE', role = 'ROLE_OPERATOR' WHERE id = 3;"
    )

    user_rows = [
        f"(4, 'admin1', 'admin1@ticketbooking.com', {sql_str(HASH_ADMIN)}, 'Quản Trị Viên 1', '0901000002', 'ROLE_ADMIN', 'ACTIVE')",
        f"(5, 'customer2', 'customer2@ticketbooking.com', {sql_str(HASH_CUSTOMER)}, 'Trần Bảo Ngọc', '0902345678', 'ROLE_CUSTOMER', 'ACTIVE')",
    ]
    for uid, uname, email, fname, phone in operator_users:
        user_rows.append(
            f"({uid}, {sql_str(uname)}, {sql_str(email)}, {sql_str(HASH_OPERATOR)}, {sql_str(fname)}, {sql_str(phone)}, 'ROLE_OPERATOR', 'ACTIVE')"
        )
    customer_ids = [2, 5]
    for idx, (uname, email, fname, phone) in enumerate(vn_customers, start=11):
        customer_ids.append(idx)
        user_rows.append(
            f"({idx}, {sql_str(uname)}, {sql_str(email)}, {sql_str(HASH_CUSTOMER)}, {sql_str(fname)}, {sql_str(phone)}, 'ROLE_CUSTOMER', 'ACTIVE')"
        )

    lines.append(
        "INSERT INTO users (id, username, email, password_hash, full_name, phone, role, status) VALUES\n  "
        + ",\n  ".join(user_rows)
        + ";"
    )
    lines.append("")

    # 3. Bus Operators (6 nhà xe: 5 ACTIVE + 1 PENDING_APPROVAL)
    operators = [
        # (id, user_id, business_name, brand_name, tax_code, phone, email, commission, status, logo_url, desc)
        (1, 3, "Công ty Cổ phần Xe khách Phương Trang", "Phương Trang - FUTA", "0302544425", "19006067", "hotro@futabus.vn", Decimal("8.00"), "ACTIVE",
         "/seed-assets/logos/futa.png",
         "Hệ thống xe giường nằm & Limousine chất lượng cao phủ khắp các tỉnh thành."),
        (2, 6, "Công ty TNHH Vận tải Thành Bưởi", "Thành Bưởi", "0303923012", "19006079", "cskh@thanhbuoi.com.vn", Decimal("8.50"), "ACTIVE",
         "/seed-assets/logos/thanhbuoi.png",
         "Chuyên tuyến TP.HCM - Đà Lạt - Cần Thơ với dòng xe phòng đôi VIP."),
        (3, 7, "Công ty TNHH Kumho Samco Buslines", "Kumho Samco", "0305298841", "02835116861", "booking@kumhosamco.com.vn", Decimal("9.00"), "ACTIVE",
         "/seed-assets/logos/kumho.png",
         "Liên doanh vận tải hành khách tuyến cố định khu vực phía Nam & Tây Nguyên."),
        (4, 8, "Công ty Cổ phần Vận tải Hoàng Long", "Hoàng Long", "0200426198", "02253920920", "contact@hoanglongasia.com", Decimal("10.00"), "ACTIVE",
         "/seed-assets/logos/hoanglong.png",
         "Vận tải hành khách liên tỉnh Bắc - Trung - Nam bằng xe giường nằm thế hệ mới."),
        (5, 9, "Công ty TNHH Vận tải Sao Việt", "Sao Việt Sapa", "0104892134", "19006746", "cskh@saovietbus.vn", Decimal("9.50"), "ACTIVE",
         "/seed-assets/logos/saoviet.png",
         "Chuyên tuyến Hà Nội - Lào Cai - Sa Pa với đội xe Cabin VIP & Limousine."),
        (6, 10, "Công ty TNHH Vận tải Minh Quốc", "Minh Quốc Tây Nguyên", "6100234876", "02603855855", "info@minhquocbus.vn", Decimal("9.00"), "PENDING_APPROVAL",
         "/seed-assets/logos/minhquoc.png",
         "Đối tác mới đăng ký khai thác tuyến Tây Nguyên - TP.HCM - Đà Nẵng."),
    ]
    op_rows = []
    for op in operators:
        op_rows.append(
            f"({op[0]}, {op[1]}, {sql_str(op[2])}, {sql_str(op[3])}, {sql_str(op[4])}, {sql_str(op[5])}, {sql_str(op[6])}, {sql_str(op[9])}, {sql_str(op[10])}, {op[7]}, {sql_str(op[8])})"
        )
    lines.append(
        "INSERT INTO bus_operators (id, user_id, business_name, brand_name, tax_code, contact_phone, contact_email, logo_url, description, commission_rate, status) VALUES\n  "
        + ",\n  ".join(op_rows)
        + ";"
    )
    lines.append("")

    # 4. Vehicles (22 xe cho 5 nhà xe APPROVED + 2 xe cho nhà xe 6)
    vehicles = [
        # op 1: Phương Trang (6 xe)
        (1, 1, "51B-234.56", "Thaco Mobihome 120SL", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (2, 1, "51B-318.92", "Thaco Mobihome Luxury", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (3, 1, "50F-019.45", "Hyundai Solati Limousine", "LIMOUSINE", 9, 3, 3, 1, "ACTIVE"),
        (4, 1, "51B-409.11", "Hyundai Universe Noble", "SEAT", 45, 15, 3, 3, "ACTIVE"),
        (5, 1, "50F-088.72", "Thaco Cruizer 120S", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (6, 1, "51B-512.04", "Hyundai Universe 45", "SEAT", 45, 15, 3, 3, "MAINTENANCE"),
        # op 2: Thành Bưởi (5 xe)
        (7, 2, "51B-198.33", "Thaco Cabin Đôi VIP", "LIMOUSINE", 22, 11, 2, 4, "ACTIVE"),
        (8, 2, "51B-267.89", "Thaco Mobihome 34P", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (9, 2, "50F-034.21", "Ford Transit DCar VIP", "LIMOUSINE", 9, 3, 3, 1, "ACTIVE"),
        (10, 2, "51B-390.15", "Hyundai Universe Prime", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (11, 2, "51B-445.60", "Thaco Bluesky 45", "SEAT", 45, 15, 3, 3, "ACTIVE"),
        # op 3: Kumho Samco (4 xe)
        (12, 3, "51B-601.22", "Samco Wenda Limousine", "LIMOUSINE", 24, 12, 2, 4, "ACTIVE"),
        (13, 3, "51B-618.44", "Samco Felix Giường nằm", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (14, 3, "50F-102.68", "Samco Allergo 29", "SEAT", 28, 14, 2, 2, "ACTIVE"),
        (15, 3, "51B-677.90", "Hyundai Solati DCar", "LIMOUSINE", 9, 3, 3, 1, "ACTIVE"),
        # op 4: Hoàng Long (4 xe)
        (16, 4, "15B-028.45", "Hyundai Tracomeco 34P", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (17, 4, "15B-039.12", "Thaco Mobihome 34P", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (18, 4, "15B-044.78", "Hyundai Universe 45", "SEAT", 45, 15, 3, 3, "ACTIVE"),
        (19, 4, "15B-051.99", "Kimlong 99 Luxury", "SLEEPER", 34, 17, 2, 4, "MAINTENANCE"),
        # op 5: Sao Việt (4 xe)
        (20, 5, "29B-512.88", "Thaco Cabin Cung Điện", "LIMOUSINE", 22, 11, 2, 4, "ACTIVE"),
        (21, 5, "29B-609.34", "Hyundai Universe Limousine", "LIMOUSINE", 22, 11, 2, 4, "ACTIVE"),
        (22, 5, "29B-715.20", "Thaco Mobihome 34P", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
        (23, 5, "29F-018.55", "Ford Transit Limousine", "LIMOUSINE", 9, 3, 3, 1, "ACTIVE"),
        # op 6: Minh Quốc (1 xe)
        (24, 6, "82B-005.67", "Thaco Mobihome 34P", "SLEEPER", 34, 17, 2, 4, "ACTIVE"),
    ]
    veh_rows = []
    for v in vehicles:
        veh_rows.append(
            f"({v[0]}, {v[1]}, {sql_str(v[2])}, {sql_str(v[3])}, {sql_str(v[4])}, {v[5]}, {v[6]}, {v[7]}, {v[8]}, {sql_str(v[9])})"
        )
    lines.append(
        "INSERT INTO vehicles (id, operator_id, plate_number, model_name, vehicle_type, total_seats, seat_rows, seats_per_row, vip_rows, status) VALUES\n  "
        + ",\n  ".join(veh_rows)
        + ";"
    )
    lines.append("")

    # 5. Drivers (26 tài xế)
    drivers_data = [
        (1, 1, "Nguyễn Văn Hùng", "0903111001", "790145001234", "ACTIVE"),
        (2, 1, "Trần Thanh Tùng", "0903111002", "790145001235", "ACTIVE"),
        (3, 1, "Lê Minh Khoa", "0903111003", "790145001236", "ACTIVE"),
        (4, 1, "Phạm Hoàng Phúc", "0903111004", "790145001237", "ACTIVE"),
        (5, 1, "Võ Tấn Tài", "0903111005", "790145001238", "ACTIVE"),
        (6, 1, "Đỗ Văn Nam", "0903111006", "790145001239", "INACTIVE"),
        (7, 2, "Bùi Quốc Khánh", "0918222001", "790156002001", "ACTIVE"),
        (8, 2, "Huỳnh Văn Dũng", "0918222002", "790156002002", "ACTIVE"),
        (9, 2, "Nguyễn Tấn Đạt", "0918222003", "790156002003", "ACTIVE"),
        (10, 2, "Trần Quang Vinh", "0918222004", "790156002004", "ACTIVE"),
        (11, 2, "Phan Văn Long", "0918222005", "790156002005", "ACTIVE"),
        (12, 3, "Ngô Minh Trí", "0908333001", "790166003001", "ACTIVE"),
        (13, 3, "Đặng Hữu Nghĩa", "0908333002", "790166003002", "ACTIVE"),
        (14, 3, "Lý Văn Sang", "0908333003", "790166003003", "ACTIVE"),
        (15, 3, "Trương Công Hậu", "0908333004", "790166003004", "ACTIVE"),
        (16, 4, "Vũ Hải Đăng", "0912444001", "310144004001", "ACTIVE"),
        (17, 4, "Phạm Đức Thắng", "0912444002", "310144004002", "ACTIVE"),
        (18, 4, "Nguyễn Văn Cường", "0912444003", "310144004003", "ACTIVE"),
        (19, 4, "Trịnh Xuân Trường", "0912444004", "310144004004", "ACTIVE"),
        (20, 5, "Hoàng Văn Quyết", "0983555001", "010155005001", "ACTIVE"),
        (21, 5, "Đinh Quang Hải", "0983555002", "010155005002", "ACTIVE"),
        (22, 5, "Lê Anh Tuấn", "0983555003", "010155005003", "ACTIVE"),
        (23, 5, "Nguyễn Tiến Lợi", "0983555004", "010155005004", "ACTIVE"),
        (24, 6, "Trần Văn Hòa", "0935666001", "620166006001", "ACTIVE"),
    ]
    drv_rows = [
        f"({d[0]}, {d[1]}, {sql_str(d[2])}, {sql_str(d[3])}, {sql_str(d[4])}, {sql_str(d[5])})"
        for d in drivers_data
    ]
    lines.append(
        "INSERT INTO drivers (id, operator_id, full_name, phone, license_number, status) VALUES\n  "
        + ",\n  ".join(drv_rows)
        + ";"
    )
    lines.append("")

    # 6. Stations (20 bến xe chuẩn 3 miền kèm tọa độ GPS thực tế)
    stations = [
        (1, "BXMDM", "Bến xe Miền Đông Mới", "Hồ Chí Minh", Decimal("10.8794000"), Decimal("106.8141000")),
        (2, "BXMT", "Bến xe Miền Tây", "Hồ Chí Minh", Decimal("10.7412000"), Decimal("106.6194000")),
        (3, "BXAS", "Bến xe An Sương", "Hồ Chí Minh", Decimal("10.8439000"), Decimal("106.6134000")),
        (4, "BXDL", "Bến xe Liên tỉnh Đà Lạt", "Đà Lạt", Decimal("11.9267000"), Decimal("108.4452000")),
        (5, "BXNT", "Bến xe Phía Nam Nha Trang", "Nha Trang", Decimal("12.2388000"), Decimal("109.1462000")),
        (6, "BXPT", "Bến xe Bắc Phan Thiết", "Phan Thiết", Decimal("10.9415000"), Decimal("108.1058000")),
        (7, "BXVT", "Bến xe Vũng Tàu", "Vũng Tàu", Decimal("10.3547000"), Decimal("107.0843000")),
        (8, "BXCT", "Bến xe Trung tâm Cần Thơ", "Cần Thơ", Decimal("10.0085000"), Decimal("105.7524000")),
        (9, "BXCM", "Bến xe Cà Mau", "Cà Mau", Decimal("9.1852000"), Decimal("105.1665000")),
        (10, "BXDNG", "Bến xe Trung tâm Đà Nẵng", "Đà Nẵng", Decimal("16.0537000"), Decimal("108.1714000")),
        (11, "BXHUE", "Bến xe Phía Nam Huế", "Huế", Decimal("16.4472000"), Decimal("107.6039000")),
        (12, "BXQN", "Bến xe Trung tâm Quy Nhơn", "Quy Nhơn", Decimal("13.7583000"), Decimal("109.2089000")),
        (13, "BXBMT", "Bến xe Phía Bắc Buôn Ma Thuột", "Buôn Ma Thuột", Decimal("12.6951000"), Decimal("108.0754000")),
        (14, "BXMD", "Bến xe Mỹ Đình", "Hà Nội", Decimal("21.0285000"), Decimal("105.7783000")),
        (15, "BXGB", "Bến xe Giáp Bát", "Hà Nội", Decimal("20.9802000"), Decimal("105.8414000")),
        (16, "BXNN", "Bến xe Nước Ngầm", "Hà Nội", Decimal("20.9647000"), Decimal("105.8421000")),
        (17, "BXSP", "Bến xe Sa Pa", "Sa Pa", Decimal("22.3364000"), Decimal("103.8438000")),
        (18, "BXHP", "Bến xe Thượng Lý Hải Phòng", "Hải Phòng", Decimal("20.8651000"), Decimal("106.6473000")),
        (19, "BXHL", "Bến xe Bãi Cháy Hạ Long", "Hạ Long", Decimal("20.9587000"), Decimal("107.0241000")),
        (20, "BXVNH", "Bến xe Bắc Vinh", "Vinh", Decimal("18.7165000"), Decimal("105.6673000")),
    ]
    st_rows = [f"({s[0]}, {sql_str(s[1])}, {sql_str(s[2])}, {sql_str(s[3])}, {s[4]:.7f}, {s[5]:.7f})" for s in stations]
    lines.append(
        "INSERT INTO stations (id, code, name, city, latitude, longitude) VALUES\n  " + ",\n  ".join(st_rows) + ";"
    )
    lines.append("")

    # 7. Trips (~380+ chuyến xe thực tế, tập trung mật độ cao ở các tuyến phổ biến) + Seats
    # Định nghĩa các tuyến theo 2 nhóm: tuyến trọng điểm (chạy nhiều khung giờ/ngày) và tuyến liên tỉnh thường
    hot_routes = [
        # (op_id, vehicle_id, dep_id, arr_id, duration_hours, base_price, dep_hours)
        (1, 1, 1, 4, 7.0, 290000, [7, 13, 21, 23]),     # HCM -> Đà Lạt (Phương Trang)
        (1, 2, 4, 1, 7.0, 290000, [8, 14, 22]),         # Đà Lạt -> HCM (Phương Trang)
        (2, 7, 1, 4, 7.0, 420000, [9, 16, 22]),         # HCM -> Đà Lạt Cabin Đôi (Thành Bưởi)
        (2, 8, 4, 1, 7.0, 300000, [10, 17, 23]),        # Đà Lạt -> HCM (Thành Bưởi)
        (1, 3, 1, 7, 2.5, 190000, [6, 9, 13, 17, 20]),  # HCM -> Vũng Tàu Limousine (Phương Trang)
        (3, 15, 1, 7, 2.5, 200000, [7, 11, 15, 19]),    # HCM -> Vũng Tàu Limousine (Kumho)
        (1, 4, 2, 8, 3.5, 165000, [6, 10, 14, 18]),     # HCM -> Cần Thơ (Phương Trang)
        (2, 9, 2, 8, 3.5, 220000, [8, 12, 16, 20]),     # HCM -> Cần Thơ Limousine (Thành Bưởi)
        (1, 5, 1, 5, 8.0, 320000, [8, 20, 22]),         # HCM -> Nha Trang (Phương Trang)
        (3, 13, 1, 5, 8.0, 310000, [9, 21]),            # HCM -> Nha Trang (Kumho)
        (3, 14, 1, 6, 3.5, 210000, [7, 11, 15]),        # HCM -> Phan Thiết (Kumho)
        (5, 20, 14, 17, 5.5, 480000, [7, 13, 22]),      # Hà Nội -> Sa Pa Cabin (Sao Việt)
        (5, 21, 17, 14, 5.5, 480000, [8, 14, 23]),      # Sa Pa -> Hà Nội (Sao Việt)
        (5, 23, 14, 17, 5.5, 420000, [9, 21]),          # Hà Nội -> Sa Pa Limousine (Sao Việt)
        (4, 18, 16, 18, 2.0, 130000, [7, 11, 15, 19]),  # Hà Nội -> Hải Phòng (Hoàng Long)
        (5, 22, 14, 19, 3.0, 240000, [8, 13, 17]),      # Hà Nội -> Hạ Long (Sao Việt)
    ]

    standard_routes = [
        (1, 1, 2, 9, 7.0, 260000, [8, 21]),             # HCM -> Cà Mau
        (1, 2, 10, 11, 2.5, 120000, [9, 15]),           # Đà Nẵng -> Huế
        (2, 10, 8, 4, 10.0, 390000, [20]),              # Cần Thơ -> Đà Lạt
        (3, 12, 1, 13, 8.0, 350000, [9, 21]),           # HCM -> Buôn Ma Thuột
        (4, 16, 15, 10, 15.0, 520000, [18]),            # Hà Nội -> Đà Nẵng
        (4, 17, 16, 20, 6.0, 250000, [8, 20]),          # Hà Nội -> Vinh
        (4, 16, 10, 12, 6.0, 260000, [10]),             # Đà Nẵng -> Quy Nhơn
    ]

    veh_map = {v[0]: v for v in vehicles}
    op_map = {op[0]: op for op in operators}

    trips = []
    trip_id = 1

    # Sinh lịch trình từ -5 ngày trước đến +10 ngày tới (16 ngày)
    for day_offset in range(-5, 11):
        target_day = BASE_NOW + timedelta(days=day_offset)
        is_past = day_offset < 0

        # Các tuyến HOT chạy đủ các khung giờ mỗi ngày
        for rt in hot_routes:
            op_id, veh_id, dep_id, arr_id, dur_h, price, hours = rt
            v = veh_map[veh_id]
            for h in hours:
                dep_time = target_day.replace(hour=h, minute=(trip_id % 2) * 30, second=0)
                # Nếu là hôm nay mà giờ chạy đã qua -> đánh dấu DEPARTED/SETTLED để hợp lý
                if dep_time < BASE_NOW - timedelta(hours=2):
                    st = "DEPARTED"
                    stl = "SETTLED"
                else:
                    st = "SCHEDULED"
                    stl = "UNSETTLED"
                # Giả lập 1 vài chuyến bị hủy hợp lý ở tương lai xa
                if day_offset >= 3 and trip_id % 59 == 0:
                    st = "CANCELLED"
                    stl = "UNSETTLED"
                arr_time = dep_time + timedelta(minutes=int(dur_h * 60))
                trips.append({
                    "id": trip_id,
                    "code": f"VB-{dep_time.strftime('%m%d')}-{trip_id:03d}",
                    "op_id": op_id,
                    "veh_id": veh_id,
                    "dep_id": dep_id,
                    "arr_id": arr_id,
                    "dep_time": dep_time,
                    "arr_time": arr_time,
                    "total_seats": v[5],
                    "rows": v[6],
                    "per_row": v[7],
                    "vip_rows": v[8],
                    "base_price": Decimal(price),
                    "status": st,
                    "settlement_status": stl,
                })
                trip_id += 1

        # Các tuyến liên tỉnh thường: chạy cách ngày hoặc ít khung giờ hơn
        for idx_sr, rt in enumerate(standard_routes):
            if day_offset % 2 != (idx_sr % 2) and day_offset not in (0, 1):
                continue
            op_id, veh_id, dep_id, arr_id, dur_h, price, hours = rt
            v = veh_map[veh_id]
            for h in hours:
                dep_time = target_day.replace(hour=h, minute=0, second=0)
                if dep_time < BASE_NOW - timedelta(hours=2):
                    st = "DEPARTED"
                    stl = "SETTLED"
                else:
                    st = "SCHEDULED"
                    stl = "UNSETTLED"
                arr_time = dep_time + timedelta(minutes=int(dur_h * 60))
                trips.append({
                    "id": trip_id,
                    "code": f"VB-{dep_time.strftime('%m%d')}-{trip_id:03d}",
                    "op_id": op_id,
                    "veh_id": veh_id,
                    "dep_id": dep_id,
                    "arr_id": arr_id,
                    "dep_time": dep_time,
                    "arr_time": arr_time,
                    "total_seats": v[5],
                    "rows": v[6],
                    "per_row": v[7],
                    "vip_rows": v[8],
                    "base_price": Decimal(price),
                    "status": st,
                    "settlement_status": stl,
                })
                trip_id += 1

    trip_rows = []
    for t in trips:
        trip_rows.append(
            f"({t['id']}, {sql_str(t['code'])}, {t['op_id']}, {t['veh_id']}, {t['dep_id']}, {t['arr_id']}, "
            f"{sql_dt(t['dep_time'])}, {sql_dt(t['arr_time'])}, 'BUS', {t['total_seats']}, {t['base_price']:.2f}, "
            f"{sql_str(t['status'])}, {sql_str(t['settlement_status'])})"
        )
    lines.append(
        "INSERT INTO trips (id, trip_code, operator_id, vehicle_id, departure_station_id, arrival_station_id, departure_time, arrival_time, transport_type, total_seats, base_price, status, settlement_status) VALUES\n  "
        + ",\n  ".join(trip_rows)
        + ";"
    )
    lines.append("")

    # 8. Seats cho toàn bộ 68 chuyến
    seat_id = 1
    seat_rows = []
    seats_by_trip = {}
    for t in trips:
        trip_seats = []
        cols = ["A", "B", "C", "D"][: t["per_row"]]
        count = 0
        for r in range(1, t["rows"] + 1):
            for c in cols:
                if count >= t["total_seats"]:
                    break
                s_num = f"{c}{r:02d}"
                is_vip = r <= t["vip_rows"]
                s_type = "VIP" if is_vip else "STANDARD"
                mult = Decimal("1.20") if is_vip else Decimal("1.00")
                price = (t["base_price"] * mult).quantize(Decimal("1"), rounding=ROUND_HALF_UP)
                seat_rows.append(
                    f"({seat_id}, {t['id']}, {sql_str(s_num)}, {sql_str(s_type)}, {mult:.2f})"
                )
                trip_seats.append({"id": seat_id, "num": s_num, "price": price})
                seat_id += 1
                count += 1
        seats_by_trip[t["id"]] = trip_seats

    # Ghi batch seats để SQL gọn và chạy nhanh
    for i in range(0, len(seat_rows), 400):
        chunk = seat_rows[i : i + 400]
        lines.append(
            "INSERT INTO seats (id, trip_id, seat_number, seat_type, price_multiplier) VALUES\n  "
            + ",\n  ".join(chunk)
            + ";"
        )
    lines.append("")

    # 9. Bookings + Booking Items + Payments + Financial tracking
    customer_phones = {2: "0901234567", 5: "0902345678"}
    for idx, (_, _, _, phone) in enumerate(vn_customers, start=11):
        customer_phones[idx] = phone

    bookings_sql = []
    items_sql = []
    payments_sql = []
    booking_id = 1
    item_id = 1
    payment_id = 1

    # Theo dõi số liệu tài chính cho từng operator
    op_avail = {op[0]: Decimal("0") for op in operators}
    op_pending = {op[0]: Decimal("0") for op in operators}
    op_locked = {op[0]: Decimal("0") for op in operators}
    wallet_txs = []
    tx_id = 1

    def create_booking(trip, uid, chosen_seats, status, created_at, expires_at, pay_time=None):
        nonlocal booking_id, item_id, payment_id, tx_id
        b_ref = f"BKG_{created_at.strftime('%y%m%d')}_{booking_id:04d}"
        phone = customer_phones[uid]
        total = sum(s["price"] for s in chosen_seats)
        bookings_sql.append(
            f"({booking_id}, {sql_str(b_ref)}, {uid}, {sql_str(phone)}, {trip['id']}, {sql_str(status)}, {total:.2f}, {sql_dt(expires_at)}, {sql_dt(created_at)}, {sql_dt(created_at)})"
        )
        for s in chosen_seats:
            items_sql.append(
                f"({item_id}, {booking_id}, {s['id']}, {sql_str(s['num'])}, {s['price']:.2f})"
            )
            item_id += 1

        if status == "CONFIRMED":
            p_ref = f"PAY_{created_at.strftime('%y%m%d')}_{payment_id:04d}"
            vnp_tx = f"146{payment_id:05d}"
            payments_sql.append(
                f"({payment_id}, {sql_str(p_ref)}, {booking_id}, {total:.2f}, 'VNPAY', {sql_str(vnp_tx)}, 'SUCCESS', {sql_dt(pay_time)}, {sql_dt(created_at)})"
            )
            payment_id += 1

            # Ghi nhận ví Escrow / Settlement đồng bộ từng đồng
            op_id = trip["op_id"]
            comm_rate = op_map[op_id][7]
            comm_amt = (total * comm_rate / Decimal("100")).quantize(Decimal("1"), rounding=ROUND_HALF_UP)
            net_amt = total - comm_amt

            # 1) TICKET_ESCROW_CREDIT -> tăng pending_settlement_balance
            before_p = op_pending[op_id]
            op_pending[op_id] += net_amt
            wallet_txs.append({
                "id": tx_id, "op_id": op_id, "b_id": booking_id, "t_id": trip["id"], "p_ref": p_ref,
                "type": "TICKET_ESCROW_CREDIT", "gross": total, "rate": comm_rate, "comm": comm_amt,
                "net": net_amt, "before": before_p, "after": op_pending[op_id],
                "desc": f"Ghi có tạm giữ (Escrow) vé {b_ref} chuyến {trip['code']}",
                "created_at": pay_time,
            })
            tx_id += 1

            # 2) Nếu chuyến đã SETTLED -> chuyển từ pending sang available
            if trip["settlement_status"] == "SETTLED":
                op_pending[op_id] -= net_amt
                before_a = op_avail[op_id]
                op_avail[op_id] += net_amt
                settle_time = trip["arr_time"] + timedelta(hours=2)
                wallet_txs.append({
                    "id": tx_id, "op_id": op_id, "b_id": booking_id, "t_id": trip["id"], "p_ref": p_ref,
                    "type": "TRIP_SETTLEMENT", "gross": total, "rate": comm_rate, "comm": comm_amt,
                    "net": net_amt, "before": before_a, "after": op_avail[op_id],
                    "desc": f"Quyết toán chuyến {trip['code']} về số dư khả dụng",
                    "created_at": settle_time,
                })
                tx_id += 1

        elif status == "PENDING":
            p_ref = f"PAY_{created_at.strftime('%y%m%d')}_{payment_id:04d}"
            payments_sql.append(
                f"({payment_id}, {sql_str(p_ref)}, {booking_id}, {total:.2f}, 'VNPAY', NULL, 'PENDING', NULL, {sql_dt(created_at)})"
            )
            payment_id += 1
        elif status == "CANCELLED":
            p_ref = f"PAY_{created_at.strftime('%y%m%d')}_{payment_id:04d}"
            payments_sql.append(
                f"({payment_id}, {sql_str(p_ref)}, {booking_id}, {total:.2f}, 'VNPAY', NULL, 'FAILED', NULL, {sql_dt(created_at)})"
            )
            payment_id += 1

        booking_id += 1

    # Gán booking hợp lý theo từng chuyến (gắn customer1 & customer2 chặt vào các chuyến sắp chạy của operator1)
    scheduled_op1_assigned = 0
    for t in trips:
        t_seats = seats_by_trip[t["id"]]
        cursor = 0

        if t["status"] == "CANCELLED":
            for k in range(2):
                if cursor + 2 <= len(t_seats):
                    uid = random.choice(customer_ids)
                    ctime = t["dep_time"] - timedelta(days=2)
                    create_booking(t, uid, t_seats[cursor : cursor + 2], "CANCELLED", ctime, ctime + timedelta(minutes=15))
                    cursor += 2
            continue

        if t["status"] == "DEPARTED":
            num_conf = random.randint(3, 5)
            for k in range(num_conf):
                n_seats = random.randint(1, 2)
                if cursor + n_seats > len(t_seats):
                    break
                if t["op_id"] == 1 and k == 0 and t["id"] % 3 == 0:
                    uid = 2
                elif t["op_id"] == 1 and k == 1 and t["id"] % 4 == 0:
                    uid = 5
                else:
                    uid = random.choice(customer_ids)
                ctime = t["dep_time"] - timedelta(days=random.randint(1, 3), hours=random.randint(1, 8))
                ptime = ctime + timedelta(minutes=3)
                create_booking(t, uid, t_seats[cursor : cursor + n_seats], "CONFIRMED", ctime, ctime + timedelta(minutes=15), ptime)
                cursor += n_seats
            if cursor < len(t_seats) and t["id"] % 4 == 0:
                uid = random.choice(customer_ids)
                ctime = t["dep_time"] - timedelta(days=2)
                create_booking(t, uid, [t_seats[cursor]], "EXPIRED", ctime, ctime + timedelta(minutes=15))
        else:
            # Chuyến SCHEDULED: tỷ lệ lấp đầy thực tế hơn (từ 2 đến 6 booking/chuyến)
            num_conf = random.randint(2, 5)
            is_op1_near = (t["op_id"] == 1 and t["dep_time"] <= BASE_NOW + timedelta(days=2))
            if is_op1_near:
                scheduled_op1_assigned += 1
            for k in range(num_conf):
                n_seats = random.randint(1, 2)
                if cursor + n_seats > len(t_seats):
                    break
                if is_op1_near and scheduled_op1_assigned <= 6 and k == 0:
                    uid = 2
                elif is_op1_near and scheduled_op1_assigned <= 6 and k == 1:
                    uid = 5
                else:
                    uid = random.choice(customer_ids)
                ctime = BASE_NOW - timedelta(hours=random.randint(1, 36))
                ptime = ctime + timedelta(minutes=4)
                create_booking(t, uid, t_seats[cursor : cursor + n_seats], "CONFIRMED", ctime, ctime + timedelta(minutes=15), ptime)
                cursor += n_seats

            if is_op1_near and scheduled_op1_assigned <= 2 and cursor < len(t_seats):
                uid = 2 if scheduled_op1_assigned == 1 else 5
                create_booking(t, uid, [t_seats[cursor]], "HELD", BASE_NOW - timedelta(minutes=3), BASE_NOW + timedelta(minutes=12))
                cursor += 1

            if t["id"] % 8 == 0 and cursor < len(t_seats):
                uid = random.choice(customer_ids)
                st = "PENDING" if t["id"] % 16 == 0 else "CANCELLED"
                ctime = BASE_NOW - timedelta(hours=3)
                create_booking(t, uid, [t_seats[cursor]], st, ctime, ctime + timedelta(minutes=15))

    for i in range(0, len(bookings_sql), 200):
        lines.append(
            "INSERT INTO bookings (id, booking_reference, user_id, phone, trip_id, status, total_amount, expires_at, created_at, updated_at) VALUES\n  "
            + ",\n  ".join(bookings_sql[i : i + 200])
            + ";"
        )
    lines.append("")

    for i in range(0, len(items_sql), 300):
        lines.append(
            "INSERT INTO booking_items (id, booking_id, seat_id, seat_number, price) VALUES\n  "
            + ",\n  ".join(items_sql[i : i + 300])
            + ";"
        )
    lines.append("")

    for i in range(0, len(payments_sql), 200):
        lines.append(
            "INSERT INTO payments (id, payment_reference, booking_id, amount, payment_method, transaction_id, status, payment_time, created_at) VALUES\n  "
            + ",\n  ".join(payments_sql[i : i + 200])
            + ";"
        )
    lines.append("")

    # 10. Withdrawal Requests hợp lý từ available_balance thực tế của các nhà xe (op 1..5)
    withdrawals_sql = []
    w_id = 1
    banks = [
        ("Vietcombank", "0071000889911", "CTY CP XE KHACH PHUONG TRANG"),
        ("Techcombank", "19034567890123", "CTY TNHH VAN TAI THANH BUOI"),
        ("ACB", "8899112233", "CTY TNHH KUMHO SAMCO"),
        ("BIDV", "12310000998877", "CTY CP VAN TAI HOANG LONG"),
        ("MBBank", "0680109988776", "CTY TNHH VAN TAI SAO VIET"),
    ]
    for op_id in range(1, 6):
        avail = op_avail[op_id]
        bank_name, acc_no, holder = banks[op_id - 1]

        # 1 lệnh APPROVED (rút 30% số dư khả dụng)
        amt_app = ((avail * Decimal("0.30")) // Decimal("10000")) * Decimal("10000")
        if amt_app >= Decimal("100000"):
            before_a = op_avail[op_id]
            op_avail[op_id] -= amt_app
            req_t = BASE_NOW - timedelta(days=2)
            proc_t = BASE_NOW - timedelta(days=1, hours=18)
            wallet_txs.append({
                "id": tx_id, "op_id": op_id, "b_id": None, "t_id": None, "p_ref": f"WDR-APP-{w_id}",
                "type": "WITHDRAWAL_LOCK", "gross": amt_app, "rate": None, "comm": None,
                "net": -amt_app, "before": before_a, "after": op_avail[op_id],
                "desc": f"Khóa số dư cho yêu cầu rút tiền #{w_id}", "created_at": req_t,
            })
            tx_id += 1
            wallet_txs.append({
                "id": tx_id, "op_id": op_id, "b_id": None, "t_id": None, "p_ref": f"WDR-APP-{w_id}",
                "type": "WITHDRAWAL_PAYOUT", "gross": amt_app, "rate": None, "comm": None,
                "net": -amt_app, "before": amt_app, "after": Decimal("0"),
                "desc": f"Admin đã duyệt giải ngân yêu cầu rút #{w_id}", "created_at": proc_t,
            })
            tx_id += 1
            withdrawals_sql.append(
                f"({w_id}, {op_id}, {amt_app:.0f}, {sql_str(bank_name)}, {sql_str(acc_no)}, {sql_str(holder)}, 'APPROVED', 'Đã chuyển khoản thanh toán đối soát tuần', 1, {sql_dt(proc_t)}, {sql_str(f'seed-wdr-{w_id}')}, {sql_dt(req_t)})"
            )
            w_id += 1

        # 1 lệnh PENDING (rút 20% số dư khả dụng còn lại -> giữ trong locked_balance để Admin duyệt!)
        amt_pen = ((op_avail[op_id] * Decimal("0.20")) // Decimal("10000")) * Decimal("10000")
        if amt_pen >= Decimal("100000"):
            before_a = op_avail[op_id]
            op_avail[op_id] -= amt_pen
            op_locked[op_id] += amt_pen
            req_t = BASE_NOW - timedelta(hours=5)
            wallet_txs.append({
                "id": tx_id, "op_id": op_id, "b_id": None, "t_id": None, "p_ref": f"WDR-PEN-{w_id}",
                "type": "WITHDRAWAL_LOCK", "gross": amt_pen, "rate": None, "comm": None,
                "net": -amt_pen, "before": before_a, "after": op_avail[op_id],
                "desc": f"Khóa số dư chờ Admin duyệt rút tiền #{w_id}", "created_at": req_t,
            })
            tx_id += 1
            withdrawals_sql.append(
                f"({w_id}, {op_id}, {amt_pen:.0f}, {sql_str(bank_name)}, {sql_str(acc_no)}, {sql_str(holder)}, 'PENDING', NULL, NULL, NULL, {sql_str(f'seed-wdr-{w_id}')}, {sql_dt(req_t)})"
            )
            w_id += 1

        # 1 lệnh REJECTED cho op 1 và op 2
        if op_id in (1, 2):
            amt_rej = Decimal("200000")
            req_t = BASE_NOW - timedelta(days=3)
            proc_t = BASE_NOW - timedelta(days=2, hours=20)
            withdrawals_sql.append(
                f"({w_id}, {op_id}, {amt_rej:.0f}, {sql_str(bank_name)}, {sql_str(acc_no)}, {sql_str(holder)}, 'REJECTED', 'Sai thông tin chi nhánh ngân hàng thụ hưởng', 1, {sql_dt(proc_t)}, {sql_str(f'seed-wdr-{w_id}')}, {sql_dt(req_t)})"
            )
            w_id += 1

    # 11. Operator Wallets (id == op_id để wallet_id khớp gọn)
    wallet_rows = []
    for op in operators:
        oid = op[0]
        wallet_rows.append(
            f"({oid}, {oid}, {op_avail[oid]:.0f}, {op_pending[oid]:.0f}, {op_locked[oid]:.0f}, 0, 'VND')"
        )
    lines.append(
        "INSERT INTO operator_wallets (id, operator_id, available_balance, pending_settlement_balance, locked_balance, debt_balance, currency) VALUES\n  "
        + ",\n  ".join(wallet_rows)
        + ";"
    )
    lines.append("")

    if withdrawals_sql:
        lines.append(
            "INSERT INTO withdrawal_requests (id, operator_id, amount, bank_name, account_number, account_holder_name, status, admin_note, processed_by_admin_id, processed_at, idempotency_key, created_at) VALUES\n  "
            + ",\n  ".join(withdrawals_sql)
            + ";"
        )
        lines.append("")

    tx_rows = []
    for tx in wallet_txs:
        b_id_str = str(tx["b_id"]) if tx["b_id"] is not None else "NULL"
        t_id_str = str(tx["t_id"]) if tx["t_id"] is not None else "NULL"
        gross_str = f"{tx['gross']:.0f}" if tx["gross"] is not None else "NULL"
        rate_str = f"{tx['rate']:.2f}" if tx["rate"] is not None else "NULL"
        comm_str = f"{tx['comm']:.0f}" if tx["comm"] is not None else "NULL"
        before_str = f"{tx['before']:.0f}" if tx["before"] is not None else "NULL"
        after_str = f"{tx['after']:.0f}" if tx["after"] is not None else "NULL"
        tx_rows.append(
            f"({tx['id']}, {tx['op_id']}, {tx['op_id']}, {b_id_str}, {t_id_str}, "
            f"{sql_str(tx['p_ref'])}, {sql_str(tx['type'])}, {gross_str}, {rate_str}, {comm_str}, "
            f"{tx['net']:.0f}, {before_str}, {after_str}, {sql_str(tx['desc'])}, {sql_dt(tx['created_at'])})"
        )
    for i in range(0, len(tx_rows), 200):
        lines.append(
            "INSERT INTO wallet_transactions (id, wallet_id, operator_id, booking_id, trip_id, payment_reference, transaction_type, gross_amount, commission_rate, commission_amount, net_amount, balance_before, balance_after, description, created_at) VALUES\n  "
            + ",\n  ".join(tx_rows[i : i + 200])
            + ";"
        )
    lines.append("")

    # 12. Banners (5 banner đa dạng trạng thái dùng ảnh cục bộ /seed-assets/banners/)
    banners = [
        (1, None, "Ưu đãi Tết Dương Lịch 2027 - Giảm 15% vé tuyến Đà Lạt", "/seed-assets/banners/tet-dalat.png", "/search?to=Đà%20Lạt", "HOMEPAGE_HERO", BASE_NOW - timedelta(days=5), BASE_NOW + timedelta(days=25), 10, "ACTIVE"),
        (2, 1, "Phương Trang - Khai trương tuyến Limousine HCM ↔ Vũng Tàu", "/seed-assets/banners/futa-vungtau.png", "/search?from=Hồ%20Chí%20Minh&to=Vũng%20Tàu", "HOMEPAGE_BANNER", BASE_NOW - timedelta(days=3), BASE_NOW + timedelta(days=30), 8, "ACTIVE"),
        (3, 2, "Thành Bưởi - Trải nghiệm Cabin Đôi VIP đi Đà Lạt", "/seed-assets/banners/thanhbuoi-cabin.png", "/search?to=Đà%20Lạt", "SEARCH_SIDEBAR", BASE_NOW - timedelta(days=2), BASE_NOW + timedelta(days=20), 6, "ACTIVE"),
        (4, 5, "Sao Việt Sapa - Đặt vé khứ hồi giảm ngay 50.000đ", "/seed-assets/banners/saoviet-sapa.png", "/search?to=Sa%20Pa", "HOMEPAGE_BANNER", BASE_NOW, BASE_NOW + timedelta(days=15), 5, "PENDING_APPROVAL"),
        (5, 3, "Kumho Samco - Tuyến mới Phan Thiết cao tốc chỉ 2.5 giờ", "/seed-assets/banners/kumho-phanthiet.png", "/search?to=Phan%20Thiết", "SEARCH_SIDEBAR", BASE_NOW - timedelta(days=10), BASE_NOW - timedelta(days=1), 1, "EXPIRED"),
    ]
    b_rows = [
        f"({b[0]}, {b[1] if b[1] is not None else 'NULL'}, {sql_str(b[2])}, {sql_str(b[3])}, {sql_str(b[4])}, {sql_str(b[5])}, {sql_dt(b[6])}, {sql_dt(b[7])}, {b[8]}, {sql_str(b[9])})"
        for b in banners
    ]
    lines.append(
        "INSERT INTO banners (id, operator_id, title, image_url, target_url, position, start_date, end_date, priority, status) VALUES\n  "
        + ",\n  ".join(b_rows)
        + ";"
    )
    lines.append("")

    # 13. Notifications mẫu cho customer1 (2), operator1 (3), admin (1)
    notis = [
        (1, 2, "customer1@ticketbooking.com", "EMAIL", "PAYMENT_SUCCESS", "SENT", "Vé điện tử VeloBus - BKG_261215_0001", "Thanh toán thành công vé xe Phương Trang đi Đà Lạt.", "seed-noti-1", BASE_NOW - timedelta(days=3)),
        (2, 2, "customer1@ticketbooking.com", "EMAIL", "PAYMENT_SUCCESS", "SENT", "Vé điện tử VeloBus - BKG_261222_0085", "Thanh toán thành công vé xe tuyến TP.HCM - Đà Lạt khởi hành hôm nay.", "seed-noti-2", BASE_NOW - timedelta(hours=2)),
        (3, 2, "1000000001", "TELEGRAM", "PAYMENT_SUCCESS", "SENT", "Xác nhận đặt vé", "Vé của bạn đã được xác nhận thành công.", "seed-noti-3", BASE_NOW - timedelta(hours=1)),
        (4, 3, "hotro@futabus.vn", "EMAIL", "OPERATOR_ORDER", "SENT", "Đơn đặt vé mới trên chuyến tối nay", "Khách hàng vừa đặt 2 ghế trên chuyến VB-1222-021.", "seed-noti-4", BASE_NOW - timedelta(hours=2)),
        (5, 1, "admin@ticketbooking.com", "EMAIL", "ADMIN_ALERT", "SENT", "Báo cáo đối soát VNPay hoàn tất", "Phiên đối soát gần nhất đã khớp dữ liệu hệ thống.", "seed-noti-5", BASE_NOW - timedelta(hours=4)),
    ]
    n_rows = [
        f"({n[0]}, {n[1]}, {sql_str(n[2])}, {sql_str(n[3])}, {sql_str(n[4])}, {sql_str(n[5])}, {sql_str(n[6])}, {sql_str(n[7])}, {sql_str(n[8])}, {sql_dt(n[9])}, {sql_dt(n[9])})"
        for n in notis
    ]
    lines.append(
        "INSERT INTO notifications (id, user_id, recipient, channel, type, status, subject, content, idempotency_key, sent_at, created_at) VALUES\n  "
        + ",\n  ".join(n_rows)
        + ";"
    )
    lines.append("")

    lines.append("COMMIT;")
    lines.append("SET autocommit = 1;")
    lines.append("")
    out_path = os.path.join(os.path.dirname(__file__), "seed-realistic-data.sql")
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))

    print(
        f"Generated {out_path}: users={len(user_rows)+3}, operators={len(operators)}, "
        f"vehicles={len(vehicles)}, drivers={len(drivers_data)}, stations={len(stations)}, "
        f"trips={len(trips)}, seats={len(seat_rows)}, bookings={len(bookings_sql)}, "
        f"items={len(items_sql)}, payments={len(payments_sql)}, wallet_txs={len(wallet_txs)}"
    )


if __name__ == "__main__":
    main()
