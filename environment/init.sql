-- Database Initialization Script for Ticket Booking
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS ticket_booking_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE ticket_booking_db;

-- 1. Identity Module Tables
CREATE TABLE IF NOT EXISTS system_roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    category VARCHAR(20) NOT NULL DEFAULT 'SYSTEM', -- CUSTOMER, OPERATOR, SYSTEM
    permissions_text TEXT NOT NULL,
    system_default BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_system_roles_code_active (code, active_flag)
);

CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL,
    email VARCHAR(100) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20),
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_CUSTOMER',
    custom_role_code VARCHAR(50) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    token_version BIGINT NOT NULL DEFAULT 0,
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_users_username_active (username, active_flag),
    UNIQUE KEY uq_users_email_active (email, active_flag)
);

-- 2. Catalog Module Tables
CREATE TABLE IF NOT EXISTS stations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(10) NOT NULL,
    name VARCHAR(100) NOT NULL,
    city VARCHAR(50) NOT NULL,
    latitude DECIMAL(10,7) NULL,
    longitude DECIMAL(10,7) NULL,
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_stations_code_active (code, active_flag)
);

CREATE TABLE IF NOT EXISTS trips (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    trip_code VARCHAR(20) NOT NULL,
    operator_id BIGINT NULL,
    vehicle_id BIGINT NULL,
    departure_station_id BIGINT NOT NULL,
    arrival_station_id BIGINT NOT NULL,
    departure_time DATETIME NOT NULL,
    arrival_time DATETIME NOT NULL,
    transport_type VARCHAR(20) NOT NULL, -- FLIGHT, TRAIN, BUS
    total_seats INT NOT NULL,
    base_price DECIMAL(12,2) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    settlement_status VARCHAR(30) NOT NULL DEFAULT 'UNSETTLED',
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_trips_trip_code_active (trip_code, active_flag),
    FOREIGN KEY (departure_station_id) REFERENCES stations(id),
    FOREIGN KEY (arrival_station_id) REFERENCES stations(id),
    INDEX idx_trip_operator (operator_id),
    INDEX idx_trip_settlement (status, settlement_status, departure_time),
    INDEX idx_trip_search (status, departure_time, departure_station_id, arrival_station_id),
    INDEX idx_trip_vehicle_time (vehicle_id, departure_time, arrival_time)
);

CREATE TABLE IF NOT EXISTS seats (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    seat_number VARCHAR(10) NOT NULL,
    seat_type VARCHAR(20) NOT NULL DEFAULT 'STANDARD', -- VIP, STANDARD, ECONOMY
    price_multiplier DECIMAL(3,2) NOT NULL DEFAULT 1.00,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_trip_seat (trip_id, seat_number),
    FOREIGN KEY (trip_id) REFERENCES trips(id) ON DELETE CASCADE
);

-- 3. Booking Module Tables
CREATE TABLE IF NOT EXISTS bookings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_reference VARCHAR(36) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    phone VARCHAR(20),
    trip_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING, HELD, CONFIRMED, CANCELLED, EXPIRED
    total_amount DECIMAL(12,2) NOT NULL,
    expires_at DATETIME NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    client_request_id VARCHAR(64) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_booking_user_client_request UNIQUE (user_id, client_request_id),
    INDEX idx_booking_user (user_id),
    INDEX idx_booking_ref (booking_reference),
    INDEX idx_booking_status_exp (status, expires_at),
    INDEX idx_booking_trip_status_exp (trip_id, status, expires_at)
);

CREATE TABLE IF NOT EXISTS booking_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id BIGINT NOT NULL,
    seat_id BIGINT NOT NULL,
    seat_number VARCHAR(10) NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    FOREIGN KEY (booking_id) REFERENCES bookings(id) ON DELETE CASCADE
);

-- 4. Payment Module Tables
CREATE TABLE IF NOT EXISTS payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    payment_reference VARCHAR(50) NOT NULL UNIQUE,
    booking_id BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    payment_method VARCHAR(20) NOT NULL, -- VNPAY, MOMO
    transaction_id VARCHAR(100),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING, SUCCESS, FAILED, REFUNDED
    payment_time DATETIME,
    refund_amount DECIMAL(12,2),
    refund_reason VARCHAR(255),
    refunded_at DATETIME,
    reconciliation_required BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_pay_booking (booking_id),
    INDEX idx_pay_status_created (status, created_at),
    INDEX idx_pay_method_status_paytime (payment_method, status, payment_time),
    INDEX idx_pay_ref (payment_reference)
);

-- 5. Notification Module Tables
CREATE TABLE IF NOT EXISTS user_device_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    fcm_token VARCHAR(512) NOT NULL UNIQUE,
    device_type VARCHAR(20) NOT NULL DEFAULT 'WEB',
    last_active_at DATETIME NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_tokens (user_id),
    INDEX idx_fcm_token (fcm_token)
);

CREATE TABLE IF NOT EXISTS telegram_account_links (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    telegram_chat_id BIGINT NOT NULL UNIQUE,
    role VARCHAR(30) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    linked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_tele_user (user_id),
    INDEX idx_tele_chat (telegram_chat_id)
);

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    recipient VARCHAR(512) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    type VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    subject VARCHAR(255) NULL,
    content TEXT NOT NULL,
    metadata_json TEXT NULL,
    idempotency_key VARCHAR(128) NULL UNIQUE,
    error_message VARCHAR(500) NULL,
    sent_at DATETIME NULL,
    retry_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_noti_user_created (user_id, created_at),
    INDEX idx_noti_status (status)
);

-- 6. Partner Marketplace & Fleet Management Tables (Phase 6)
CREATE TABLE IF NOT EXISTS bus_operators (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    business_name VARCHAR(150) NOT NULL,
    brand_name VARCHAR(100) NOT NULL,
    tax_code VARCHAR(30) NOT NULL,
    contact_phone VARCHAR(20) NOT NULL,
    contact_email VARCHAR(100) NOT NULL,
    logo_url VARCHAR(500) NULL,
    description TEXT NULL,
    commission_rate DECIMAL(5,2) NULL, -- NULL = dùng global rate sàn
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_APPROVAL',
    rejection_reason VARCHAR(500) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_bus_operators_user_id_active (user_id, active_flag),
    UNIQUE KEY uq_bus_operators_tax_code_active (tax_code, active_flag),
    INDEX idx_operator_status (status)
);

CREATE TABLE IF NOT EXISTS vehicles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    plate_number VARCHAR(30) NOT NULL,
    model_name VARCHAR(100) NULL,
    vehicle_type VARCHAR(30) NOT NULL, -- SEAT, SLEEPER, LIMOUSINE
    total_seats INT NOT NULL,
    seat_rows INT NOT NULL DEFAULT 10,
    seats_per_row INT NOT NULL DEFAULT 4,
    vip_rows INT NOT NULL DEFAULT 2,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_vehicles_plate_number_active (plate_number, active_flag),
    INDEX idx_vehicle_operator (operator_id),
    FOREIGN KEY (operator_id) REFERENCES bus_operators(id)
);

CREATE TABLE IF NOT EXISTS drivers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    license_number VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_driver_operator (operator_id),
    FOREIGN KEY (operator_id) REFERENCES bus_operators(id)
);

CREATE TABLE IF NOT EXISTS operator_wallets (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL UNIQUE,
    available_balance DECIMAL(15,0) NOT NULL DEFAULT 0,
    pending_settlement_balance DECIMAL(15,0) NOT NULL DEFAULT 0,
    locked_balance DECIMAL(15,0) NOT NULL DEFAULT 0,
    debt_balance DECIMAL(15,0) NOT NULL DEFAULT 0,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (operator_id) REFERENCES bus_operators(id)
);

CREATE TABLE IF NOT EXISTS wallet_transactions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    wallet_id BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    booking_id BIGINT NULL,
    trip_id BIGINT NULL,
    payment_reference VARCHAR(100) NULL,
    transaction_type VARCHAR(40) NOT NULL,
    gross_amount DECIMAL(15,0) NULL,
    commission_rate DECIMAL(5,2) NULL,
    commission_amount DECIMAL(15,0) NULL,
    net_amount DECIMAL(15,0) NOT NULL,
    balance_before DECIMAL(15,0) NULL,
    balance_after DECIMAL(15,0) NOT NULL,
    description VARCHAR(500) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_wtx_operator (operator_id, created_at),
    INDEX idx_wtx_wallet (wallet_id),
    INDEX idx_wtx_booking_type (booking_id, transaction_type),
    FOREIGN KEY (wallet_id) REFERENCES operator_wallets(id)
);

CREATE TABLE IF NOT EXISTS withdrawal_requests (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    amount DECIMAL(15,0) NOT NULL,
    bank_name VARCHAR(100) NOT NULL,
    account_number VARCHAR(50) NOT NULL,
    account_holder_name VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    admin_note VARCHAR(500) NULL,
    processed_by_admin_id BIGINT NULL,
    processed_at DATETIME NULL,
    idempotency_key VARCHAR(100) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_withdrawal_operator_idempotency (operator_id, idempotency_key),
    INDEX idx_withdrawal_operator (operator_id),
    INDEX idx_withdrawal_status (status),
    FOREIGN KEY (operator_id) REFERENCES bus_operators(id)
);

CREATE TABLE IF NOT EXISTS banners (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NULL, -- NULL = platform banner
    title VARCHAR(200) NOT NULL,
    image_url VARCHAR(500) NOT NULL,
    target_url VARCHAR(500) NULL,
    position VARCHAR(40) NOT NULL DEFAULT 'HOMEPAGE_HERO',
    start_date DATETIME NOT NULL,
    end_date DATETIME NOT NULL,
    priority INT NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING_APPROVAL',
    rejection_reason VARCHAR(500) NULL,
    deleted_at TIMESTAMP NULL,
    deleted_by BIGINT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_banner_display (status, start_date, end_date, priority)
);

CREATE TABLE IF NOT EXISTS system_settings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    setting_key VARCHAR(100) NOT NULL UNIQUE,
    setting_value VARCHAR(500) NOT NULL,
    description VARCHAR(255) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

-- 7. Governance & Admin Audit Trail (Phase 2 AOP)
CREATE TABLE IF NOT EXISTS admin_audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_username VARCHAR(100) NOT NULL,
    actor_user_id BIGINT NULL,
    actor_roles VARCHAR(255) NOT NULL,
    actor_scope VARCHAR(20) NOT NULL DEFAULT 'ADMIN',
    action VARCHAR(80) NOT NULL,
    resource_type VARCHAR(50) NOT NULL,
    resource_id VARCHAR(100) NULL,
    outcome VARCHAR(20) NOT NULL,
    error_code VARCHAR(80) NULL,
    client_ip VARCHAR(64) NULL,
    request_uri VARCHAR(255) NULL,
    http_method VARCHAR(10) NULL,
    summary_json TEXT NULL,
    diff_json TEXT NULL,
    duration_ms BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created (created_at),
    INDEX idx_audit_actor (actor_username, created_at),
    INDEX idx_audit_resource (resource_type, resource_id, created_at),
    INDEX idx_audit_action (action, created_at),
    INDEX idx_audit_scope_created (actor_scope, created_at),
    INDEX idx_audit_user_scope_created (actor_user_id, actor_scope, created_at)
);

-- 8. Spring Batch 5.2 Metadata & VNPay End-of-Day Reconciliation Tables (Phase 3)
CREATE TABLE IF NOT EXISTS BATCH_JOB_INSTANCE (
    JOB_INSTANCE_ID BIGINT NOT NULL PRIMARY KEY,
    VERSION BIGINT,
    JOB_NAME VARCHAR(100) NOT NULL,
    JOB_KEY VARCHAR(32) NOT NULL,
    CONSTRAINT JOB_INST_UN UNIQUE (JOB_NAME, JOB_KEY)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_JOB_EXECUTION (
    JOB_EXECUTION_ID BIGINT NOT NULL PRIMARY KEY,
    VERSION BIGINT,
    JOB_INSTANCE_ID BIGINT NOT NULL,
    CREATE_TIME DATETIME(6) NOT NULL,
    START_TIME DATETIME(6) DEFAULT NULL,
    END_TIME DATETIME(6) DEFAULT NULL,
    STATUS VARCHAR(10),
    EXIT_CODE VARCHAR(2500),
    EXIT_MESSAGE VARCHAR(2500),
    LAST_UPDATED DATETIME(6),
    CONSTRAINT JOB_INST_EXEC_FK FOREIGN KEY (JOB_INSTANCE_ID) REFERENCES BATCH_JOB_INSTANCE(JOB_INSTANCE_ID)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_JOB_EXECUTION_PARAMS (
    JOB_EXECUTION_ID BIGINT NOT NULL,
    PARAMETER_NAME VARCHAR(100) NOT NULL,
    PARAMETER_TYPE VARCHAR(100) NOT NULL,
    PARAMETER_VALUE VARCHAR(2500),
    IDENTIFYING CHAR(1) NOT NULL,
    CONSTRAINT JOB_EXEC_PARAMS_FK FOREIGN KEY (JOB_EXECUTION_ID) REFERENCES BATCH_JOB_EXECUTION(JOB_EXECUTION_ID)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_STEP_EXECUTION (
    STEP_EXECUTION_ID BIGINT NOT NULL PRIMARY KEY,
    VERSION BIGINT NOT NULL,
    STEP_NAME VARCHAR(100) NOT NULL,
    JOB_EXECUTION_ID BIGINT NOT NULL,
    CREATE_TIME DATETIME(6) NOT NULL,
    START_TIME DATETIME(6) DEFAULT NULL,
    END_TIME DATETIME(6) DEFAULT NULL,
    STATUS VARCHAR(10),
    COMMIT_COUNT BIGINT,
    READ_COUNT BIGINT,
    FILTER_COUNT BIGINT,
    WRITE_COUNT BIGINT,
    READ_SKIP_COUNT BIGINT,
    WRITE_SKIP_COUNT BIGINT,
    PROCESS_SKIP_COUNT BIGINT,
    ROLLBACK_COUNT BIGINT,
    EXIT_CODE VARCHAR(2500),
    EXIT_MESSAGE VARCHAR(2500),
    LAST_UPDATED DATETIME(6),
    CONSTRAINT JOB_EXEC_STEP_FK FOREIGN KEY (JOB_EXECUTION_ID) REFERENCES BATCH_JOB_EXECUTION(JOB_EXECUTION_ID)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_STEP_EXECUTION_CONTEXT (
    STEP_EXECUTION_ID BIGINT NOT NULL PRIMARY KEY,
    SHORT_CONTEXT VARCHAR(2500) NOT NULL,
    SERIALIZED_CONTEXT TEXT,
    CONSTRAINT STEP_EXEC_CTX_FK FOREIGN KEY (STEP_EXECUTION_ID) REFERENCES BATCH_STEP_EXECUTION(STEP_EXECUTION_ID)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_JOB_EXECUTION_CONTEXT (
    JOB_EXECUTION_ID BIGINT NOT NULL PRIMARY KEY,
    SHORT_CONTEXT VARCHAR(2500) NOT NULL,
    SERIALIZED_CONTEXT TEXT,
    CONSTRAINT JOB_EXEC_CTX_FK FOREIGN KEY (JOB_EXECUTION_ID) REFERENCES BATCH_JOB_EXECUTION(JOB_EXECUTION_ID)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS BATCH_STEP_EXECUTION_SEQ (
    ID BIGINT NOT NULL,
    UNIQUE_KEY CHAR(1) NOT NULL,
    CONSTRAINT UNIQUE_KEY_UN_STEP UNIQUE (UNIQUE_KEY)
) ENGINE=InnoDB;
INSERT INTO BATCH_STEP_EXECUTION_SEQ (ID, UNIQUE_KEY)
SELECT * FROM (SELECT 0 AS ID, '0' AS UNIQUE_KEY) AS tmp
WHERE NOT EXISTS (SELECT * FROM BATCH_STEP_EXECUTION_SEQ);

CREATE TABLE IF NOT EXISTS BATCH_JOB_EXECUTION_SEQ (
    ID BIGINT NOT NULL,
    UNIQUE_KEY CHAR(1) NOT NULL,
    CONSTRAINT UNIQUE_KEY_UN_JOB_EXEC UNIQUE (UNIQUE_KEY)
) ENGINE=InnoDB;
INSERT INTO BATCH_JOB_EXECUTION_SEQ (ID, UNIQUE_KEY)
SELECT * FROM (SELECT 0 AS ID, '0' AS UNIQUE_KEY) AS tmp
WHERE NOT EXISTS (SELECT * FROM BATCH_JOB_EXECUTION_SEQ);

CREATE TABLE IF NOT EXISTS BATCH_JOB_SEQ (
    ID BIGINT NOT NULL,
    UNIQUE_KEY CHAR(1) NOT NULL,
    CONSTRAINT UNIQUE_KEY_UN_JOB UNIQUE (UNIQUE_KEY)
) ENGINE=InnoDB;
INSERT INTO BATCH_JOB_SEQ (ID, UNIQUE_KEY)
SELECT * FROM (SELECT 0 AS ID, '0' AS UNIQUE_KEY) AS tmp
WHERE NOT EXISTS (SELECT * FROM BATCH_JOB_SEQ);

CREATE TABLE IF NOT EXISTS reconciliation_runs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    statement_date DATE NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_checksum_sha256 VARCHAR(64) NOT NULL,
    storage_path VARCHAR(500) NOT NULL,
    triggered_by VARCHAR(100) NOT NULL,
    batch_job_execution_id BIGINT NULL,
    dispatch_owner VARCHAR(64) NULL,
    dispatch_lease_until DATETIME NULL,
    status VARCHAR(30) NOT NULL,
    total_rows INT NOT NULL DEFAULT 0,
    matched_count INT NOT NULL DEFAULT 0,
    discrepancy_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    error_message VARCHAR(500) NULL,
    started_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_reconcile_checksum (file_checksum_sha256),
    INDEX idx_reconcile_date_status (statement_date, status)
);

CREATE TABLE IF NOT EXISTS reconciliation_discrepancies (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    run_id BIGINT NOT NULL,
    payment_id BIGINT NULL,
    payment_reference VARCHAR(50) NOT NULL,
    vnpay_transaction_no VARCHAR(100) NULL,
    discrepancy_type VARCHAR(40) NOT NULL,
    system_status VARCHAR(30) NULL,
    vnpay_response_code VARCHAR(20) NULL,
    system_amount DECIMAL(12,2) NULL,
    vnpay_amount DECIMAL(12,2) NULL,
    resolved BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_discrepancy_run_ref_type (run_id, payment_reference, discrepancy_type),
    INDEX idx_discrepancy_run (run_id),
    INDEX idx_discrepancy_payment (payment_id),
    FOREIGN KEY (run_id) REFERENCES reconciliation_runs(id) ON DELETE CASCADE
);

INSERT INTO system_settings (setting_key, setting_value, description) VALUES
('COMMISSION_RATE_DEFAULT', '10.0', 'Tỷ lệ hoa hồng mặc định toàn sàn (%)'),
('AUDIT_LOG_RETENTION_DAYS', '3', 'Số ngày lưu trữ nhật ký hoạt động hệ thống (1-90 ngày)')
ON DUPLICATE KEY UPDATE setting_value=VALUES(setting_value);

-- Seed Data (Initial Stations & Sample Data)
INSERT INTO stations (code, name, city) VALUES 
('HAN', 'Sân bay Quốc tế Nội Bài', 'Hà Nội'),
('SGN', 'Sân bay Quốc tế Tân Sơn Nhất', 'Hồ Chí Minh'),
('DAD', 'Sân bay Quốc tế Đà Nẵng', 'Đà Nẵng')
ON DUPLICATE KEY UPDATE name=VALUES(name);

-- Seed Data (Initial Promotional Banners)
INSERT INTO banners (id, operator_id, title, image_url, target_url, position, start_date, end_date, priority, status) VALUES
(1, NULL, 'Ưu Đãi Tuyến Đường Vàng: Hà Nội - Đà Nẵng', 'https://images.unsplash.com/photo-1544620347-c4fd4a3d5957?auto=format&fit=crop&w=800&q=80', '/search?from=HAN&to=DAD', 'HOMEPAGE_BANNER', '2026-01-01 00:00:00', '2027-12-31 23:59:59', 10, 'ACTIVE'),
(2, NULL, 'Trải Nghiệm Dòng Xe Limousine VIP Cao Cấp', 'https://images.unsplash.com/photo-1570125909232-eb263c188f7e?auto=format&fit=crop&w=800&q=80', '/search?from=SGN&to=DAD', 'HOMEPAGE_BANNER', '2026-01-01 00:00:00', '2027-12-31 23:59:59', 5, 'ACTIVE'),
(3, NULL, 'Bảo Hiểm Chuyến Đi Toàn Diện VeloBus Care', 'https://images.unsplash.com/photo-1449965408869-eaa3f722e40d?auto=format&fit=crop&w=800&q=80', '/', 'SEARCH_SIDEBAR', '2026-01-01 00:00:00', '2027-12-31 23:59:59', 10, 'ACTIVE')
ON DUPLICATE KEY UPDATE title=VALUES(title), image_url=VALUES(image_url), status=VALUES(status);
