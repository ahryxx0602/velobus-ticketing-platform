package com.ticket.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * DB-001: Versioned Schema Migration Runner chạy tự động trước Hibernate EntityManagerFactory (ddl-auto: validate).
 * Đảm bảo cả Fresh Database lẫn Existing Brownfield Database đều được nâng cấp an toàn, có bảng lịch sử phiên bản
 * `schema_version_history`, Idempotent 100% và tuyệt đối không xóa dữ liệu hiện có.
 */
@Slf4j
@Configuration
public class DatabaseSchemaMigrationConfig {

    @Bean
    public static BeanFactoryPostProcessor entityManagerFactoryMigrationDependencyPostProcessor() {
        return new BeanFactoryPostProcessor() {
            @Override
            public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
                if (beanFactory.containsBeanDefinition("entityManagerFactory")) {
                    BeanDefinition emfDef = beanFactory.getBeanDefinition("entityManagerFactory");
                    emfDef.setDependsOn("databaseSchemaMigrationRunner");
                }
            }
        };
    }

    @Bean(name = "databaseSchemaMigrationRunner")
    public DatabaseSchemaMigrationRunner databaseSchemaMigrationRunner(DataSource dataSource) {
        return new DatabaseSchemaMigrationRunner(dataSource);
    }

    public static class DatabaseSchemaMigrationRunner implements InitializingBean {

        private final DataSource dataSource;

        public DatabaseSchemaMigrationRunner(DataSource dataSource) {
            this.dataSource = dataSource;
        }

        @Override
        public void afterPropertiesSet() throws Exception {
            executeMigrations();
        }

        private static final String MIGRATION_LOCK_NAME = "velobus_schema_migration";
        private static final int MIGRATION_LOCK_TIMEOUT_SECONDS = 30;

        public void executeMigrations() throws Exception {
            try (Connection conn = dataSource.getConnection()) {
                boolean mysqlAdvisoryLockAcquired = acquireMySqlAdvisoryLockIfSupported(conn);
                try {
                    ensureSchemaVersionTable(conn);
                    applyV1BaselineIfAbsent(conn);
                    applyV2AddUserTokenVersionIfAbsent(conn);
                    applyV3AddBookingClientRequestIdIfAbsent(conn);
                    applyV4ScopeWithdrawalIdempotencyKeyPerOperatorIfAbsent(conn);
                    applyV5CreateAdminAuditLogsIfAbsent(conn);
                    applyV6CreateSpringBatchAndReconciliationIfAbsent(conn);
                    applyV7AddReconciliationFencingAndPaymentTimeIndexIfAbsent(conn);
                    applyV8AddStationCoordinatesIfAbsent(conn);
                    applyV9AddSoftDeleteAndActiveFlagIfAbsent(conn);
                    applyV10ExtendAdminAuditLogsIfAbsent(conn);
                } finally {
                    if (mysqlAdvisoryLockAcquired) {
                        releaseMySqlAdvisoryLock(conn);
                    }
                }
            }
        }

        private boolean acquireMySqlAdvisoryLockIfSupported(Connection conn) throws Exception {
            String productName = conn.getMetaData().getDatabaseProductName();
            String lowerProduct = productName != null ? productName.toLowerCase(java.util.Locale.ROOT) : "";
            if (!lowerProduct.contains("mysql") && !lowerProduct.contains("mariadb")) {
                return false;
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT GET_LOCK(?, ?)")) {
                ps.setString(1, MIGRATION_LOCK_NAME);
                ps.setInt(2, MIGRATION_LOCK_TIMEOUT_SECONDS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) == 1 && !rs.wasNull()) {
                        log.info("[DB-MIGRATION] Đã giữ MySQL advisory lock '{}'", MIGRATION_LOCK_NAME);
                        return true;
                    }
                }
            }
            throw new IllegalStateException(
                    "Could not acquire MySQL schema migration lock '" + MIGRATION_LOCK_NAME + "' within "
                            + MIGRATION_LOCK_TIMEOUT_SECONDS + "s");
        }

        private void releaseMySqlAdvisoryLock(Connection conn) {
            try (PreparedStatement ps = conn.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                ps.setString(1, MIGRATION_LOCK_NAME);
                ps.executeQuery();
                log.info("[DB-MIGRATION] Đã giải phóng MySQL advisory lock '{}'", MIGRATION_LOCK_NAME);
            } catch (Exception e) {
                log.warn("[DB-MIGRATION] Không thể giải phóng MySQL advisory lock '{}': {}", MIGRATION_LOCK_NAME, e.getMessage());
            }
        }

        private void ensureSchemaVersionTable(Connection conn) throws Exception {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS schema_version_history (
                            version VARCHAR(50) NOT NULL PRIMARY KEY,
                            description VARCHAR(255) NOT NULL,
                            checksum VARCHAR(64) NOT NULL,
                            installed_on TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            success BOOLEAN NOT NULL
                        )
                        """);
            }
        }

        private void applyV1BaselineIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V1")) {
                return;
            }
            recordVersion(conn, "V1", "Baseline VeloBus Schema", "v1-baseline-sha256-verified");
            log.info("[DB MIGRATION] Recorded V1 baseline schema in schema_version_history");
        }

        private void applyV2AddUserTokenVersionIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V2")) {
                return;
            }
            if (tableExists(conn, "users") && !columnExists(conn, "users", "token_version")) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE users ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0");
                    log.info("[DB MIGRATION] Applied V2: Added column token_version to users table");
                }
            }
            recordVersion(conn, "V2", "Add persistent token_version column to users", "v2-users-token-version-sha256");
            log.info("[DB MIGRATION] Recorded V2 migration in schema_version_history");
        }

        private void applyV3AddBookingClientRequestIdIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V3")) {
                if (!verifyV3SchemaState(conn)) {
                    throw new IllegalStateException("Migration V3 recorded as applied in schema_version_history, but required schema (column or unique index) is missing or corrupted");
                }
                return;
            }

            if (!tableExists(conn, "bookings")) {
                log.warn("[DB MIGRATION] Table 'bookings' does not exist; skipping V3");
                return;
            }

            // 1. Check and add column independently
            if (!columnExists(conn, "bookings", "client_request_id")) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE bookings ADD COLUMN client_request_id VARCHAR(64) NULL");
                    log.info("[DB MIGRATION] Applied V3: Added column client_request_id to bookings table");
                }
            }

            // 2. Validate existing data before creating unique constraint
            validateNoDuplicateClientRequests(conn);

            // 3. Check and add unique constraint independently
            if (!uniqueIndexExists(conn, "bookings", "uk_booking_user_client_request", java.util.List.of("user_id", "client_request_id"))) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE bookings ADD CONSTRAINT uk_booking_user_client_request UNIQUE (user_id, client_request_id)");
                    log.info("[DB MIGRATION] Applied V3: Added constraint uk_booking_user_client_request to bookings table");
                }
            }

            // 4. Strict Post-Verification of MySQL metadata before recording version
            if (!verifyV3SchemaState(conn)) {
                throw new IllegalStateException("[DB MIGRATION] Verification failed for V3: client_request_id or uk_booking_user_client_request is not properly established in MySQL metadata");
            }

            recordVersion(conn, "V3", "Add client_request_id and unique constraint to bookings", "v3-bookings-client-request-id-sha256");
            log.info("[DB MIGRATION] Recorded V3 migration in schema_version_history");
        }

        private void validateNoDuplicateClientRequests(Connection conn) throws Exception {
            String checkSql = """
                    SELECT COUNT(*) FROM (
                        SELECT user_id, client_request_id, COUNT(*) as cnt
                        FROM bookings
                        WHERE client_request_id IS NOT NULL
                        GROUP BY user_id, client_request_id
                        HAVING cnt > 1
                    ) duplicates
                    """;
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(checkSql)) {
                if (rs.next() && rs.getInt(1) > 0) {
                    throw new IllegalStateException("Cannot apply V3 migration: found duplicate non-null (user_id, client_request_id) entries in bookings table");
                }
            }
        }

        private boolean uniqueIndexExists(Connection conn, String tableName, String indexName, java.util.List<String> expectedOrderedColumns) throws Exception {
            String sql = """
                    SELECT LOWER(column_name), seq_in_index, non_unique
                    FROM information_schema.statistics
                    WHERE table_schema = DATABASE()
                      AND LOWER(table_name) = LOWER(?)
                      AND LOWER(index_name) = LOWER(?)
                    ORDER BY seq_in_index ASC
                    """;
            java.util.List<String> actualColumns = new java.util.ArrayList<>();
            boolean isUnique = false;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, tableName);
                ps.setString(2, indexName);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        actualColumns.add(rs.getString(1));
                        isUnique = (rs.getInt(3) == 0);
                    }
                }
            }
            if (!isUnique || actualColumns.size() != expectedOrderedColumns.size()) {
                return false;
            }
            for (int i = 0; i < expectedOrderedColumns.size(); i++) {
                if (!expectedOrderedColumns.get(i).equalsIgnoreCase(actualColumns.get(i))) {
                    return false;
                }
            }
            return true;
        }

        private boolean verifyV3SchemaState(Connection conn) throws Exception {
            boolean colOk = columnExists(conn, "bookings", "client_request_id");
            boolean idxOk = uniqueIndexExists(conn, "bookings", "uk_booking_user_client_request", java.util.List.of("user_id", "client_request_id"));
            return colOk && idxOk;
        }

        /**
         * V4: Chuyển ràng buộc unique của `withdrawal_requests.idempotency_key` từ phạm vi toàn bảng
         * sang phạm vi từng nhà xe `(operator_id, idempotency_key)` để đúng mô hình multi-tenant.
         */
        private void applyV4ScopeWithdrawalIdempotencyKeyPerOperatorIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V4")) {
                return;
            }
            if (!tableExists(conn, "withdrawal_requests") || !columnExists(conn, "withdrawal_requests", "idempotency_key")) {
                return;
            }

            if (!uniqueIndexExists(conn, "withdrawal_requests", "uk_withdrawal_operator_idempotency",
                    java.util.List.of("operator_id", "idempotency_key"))) {
                validateNoDuplicateWithdrawalIdempotencyKeys(conn);
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE withdrawal_requests ADD CONSTRAINT uk_withdrawal_operator_idempotency UNIQUE (operator_id, idempotency_key)");
                    log.info("[DB MIGRATION] Applied V4: Added composite unique constraint uk_withdrawal_operator_idempotency");
                }
            }

            java.util.List<String> legacyGlobalIndexes = findSingleColumnUniqueIndexes(conn, "withdrawal_requests", "idempotency_key");
            for (String legacyIndex : legacyGlobalIndexes) {
                if ("uk_withdrawal_operator_idempotency".equalsIgnoreCase(legacyIndex)
                        || "PRIMARY".equalsIgnoreCase(legacyIndex)
                        || !legacyIndex.matches("[A-Za-z0-9_]+")) {
                    continue;
                }
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("ALTER TABLE withdrawal_requests DROP INDEX `" + legacyIndex + "`");
                    log.info("[DB MIGRATION] Applied V4: Dropped global unique index '{}' on withdrawal_requests.idempotency_key", legacyIndex);
                }
            }

            boolean compositeOk = uniqueIndexExists(conn, "withdrawal_requests", "uk_withdrawal_operator_idempotency",
                    java.util.List.of("operator_id", "idempotency_key"));
            boolean legacyGone = findSingleColumnUniqueIndexes(conn, "withdrawal_requests", "idempotency_key").isEmpty();
            if (!compositeOk || !legacyGone) {
                throw new IllegalStateException("[DB MIGRATION] Verification failed for V4: withdrawal_requests idempotency_key scope mismatch");
            }

            recordVersion(conn, "V4", "Scope withdrawal_requests idempotency_key unique constraint per operator", "v4-withdrawal-operator-idempotency-sha256");
            log.info("[DB MIGRATION] Recorded V4 migration in schema_version_history");
        }

        /**
         * V5: Tạo bảng `admin_audit_logs` phục vụ AOP Audit Trail cho các thao tác quản trị & tài chính trọng yếu.
         */
        private void applyV5CreateAdminAuditLogsIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V5")) {
                return;
            }
            if (!tableExists(conn, "admin_audit_logs")) {
                String createTableSql = """
                        CREATE TABLE IF NOT EXISTS admin_audit_logs (
                            id BIGINT AUTO_INCREMENT PRIMARY KEY,
                            actor_username VARCHAR(100) NOT NULL,
                            actor_user_id BIGINT NULL,
                            actor_roles VARCHAR(255) NOT NULL,
                            action VARCHAR(80) NOT NULL,
                            resource_type VARCHAR(50) NOT NULL,
                            resource_id VARCHAR(100) NULL,
                            outcome VARCHAR(20) NOT NULL,
                            error_code VARCHAR(80) NULL,
                            client_ip VARCHAR(64) NULL,
                            request_uri VARCHAR(255) NULL,
                            http_method VARCHAR(10) NULL,
                            summary_json TEXT NULL,
                            duration_ms BIGINT NOT NULL,
                            created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            INDEX idx_audit_created (created_at),
                            INDEX idx_audit_actor (actor_username, created_at),
                            INDEX idx_audit_resource (resource_type, resource_id, created_at),
                            INDEX idx_audit_action (action, created_at)
                        )
                        """;
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(createTableSql);
                    log.info("[DB MIGRATION] Applied V5: Created admin_audit_logs table");
                }
            }

            if (!tableExists(conn, "admin_audit_logs")) {
                throw new IllegalStateException("[DB MIGRATION] Verification failed for V5: admin_audit_logs table missing");
            }
            recordVersion(conn, "V5", "Create admin_audit_logs table for AOP governance audit trail", "v5-admin-audit-logs-sha256");
            log.info("[DB MIGRATION] Recorded V5 migration in schema_version_history");
        }

        /**
         * V6: Khởi tạo bảng metadata Spring Batch 5.2 (BATCH_*) và bảng nghiệp vụ đối soát VNPay cuối ngày.
         */
        private void applyV6CreateSpringBatchAndReconciliationIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V6")) {
                return;
            }
            if (!tableExists(conn, "BATCH_JOB_INSTANCE")) {
                org.springframework.jdbc.datasource.init.ResourceDatabasePopulator populator =
                        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                                new org.springframework.core.io.ClassPathResource("org/springframework/batch/core/schema-mysql.sql"));
                populator.populate(conn);
                log.info("[DB MIGRATION] Applied V6: Created Spring Batch 5.2 metadata tables");
            }

            if (!tableExists(conn, "reconciliation_runs")) {
                String createRunsSql = """
                        CREATE TABLE IF NOT EXISTS reconciliation_runs (
                            id BIGINT AUTO_INCREMENT PRIMARY KEY,
                            statement_date DATE NOT NULL,
                            file_name VARCHAR(255) NOT NULL,
                            file_checksum_sha256 VARCHAR(64) NOT NULL,
                            storage_path VARCHAR(500) NOT NULL,
                            triggered_by VARCHAR(100) NOT NULL,
                            batch_job_execution_id BIGINT NULL,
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
                        )
                        """;
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(createRunsSql);
                }
            }

            if (!tableExists(conn, "reconciliation_discrepancies")) {
                String createDiscrepanciesSql = """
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
                        )
                        """;
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(createDiscrepanciesSql);
                }
            }

            if (!tableExists(conn, "BATCH_JOB_INSTANCE")
                    || !tableExists(conn, "reconciliation_runs")
                    || !tableExists(conn, "reconciliation_discrepancies")) {
                throw new IllegalStateException("[DB MIGRATION] Verification failed for V6: Spring Batch or reconciliation tables missing");
            }

            recordVersion(conn, "V6", "Create Spring Batch 5.2 metadata and VNPay reconciliation tables", "v6-spring-batch-reconciliation-sha256");
            log.info("[DB MIGRATION] Recorded V6 migration in schema_version_history");
        }

        private void applyV7AddReconciliationFencingAndPaymentTimeIndexIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V7")) {
                return;
            }
            if (tableExists(conn, "reconciliation_runs")) {
                if (!columnExists(conn, "reconciliation_runs", "dispatch_owner")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE reconciliation_runs ADD COLUMN dispatch_owner VARCHAR(64) NULL");
                    }
                }
                if (!columnExists(conn, "reconciliation_runs", "dispatch_lease_until")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE reconciliation_runs ADD COLUMN dispatch_lease_until DATETIME NULL");
                    }
                }
            }
            if (tableExists(conn, "payments") && !indexExists(conn, "payments", "idx_pay_method_status_paytime")) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("CREATE INDEX idx_pay_method_status_paytime ON payments (payment_method, status, payment_time)");
                }
            }
            recordVersion(conn, "V7", "Add reconciliation dispatch fencing columns and payment_time index", "v7-reconcile-fencing-paytime-sha256");
            log.info("[DB MIGRATION] Recorded V7 migration in schema_version_history");
        }

        private boolean indexExists(Connection conn, String tableName, String indexName) throws Exception {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND LOWER(table_name) = LOWER(?) AND LOWER(index_name) = LOWER(?)")) {
                ps.setString(1, tableName);
                ps.setString(2, indexName);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && rs.getInt(1) > 0;
                }
            }
        }

        private void validateNoDuplicateWithdrawalIdempotencyKeys(Connection conn) throws Exception {
            String checkSql = """
                    SELECT COUNT(*) FROM (
                        SELECT operator_id, idempotency_key, COUNT(*) as cnt
                        FROM withdrawal_requests
                        WHERE idempotency_key IS NOT NULL
                        GROUP BY operator_id, idempotency_key
                        HAVING cnt > 1
                    ) duplicates
                    """;
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(checkSql)) {
                if (rs.next() && rs.getInt(1) > 0) {
                    throw new IllegalStateException("Cannot apply V4 migration: found duplicate (operator_id, idempotency_key) entries in withdrawal_requests");
                }
            }
        }

        private java.util.List<String> findSingleColumnUniqueIndexes(Connection conn, String tableName, String columnName) throws Exception {
            String sql = """
                    SELECT index_name
                    FROM information_schema.statistics
                    WHERE table_schema = DATABASE()
                      AND LOWER(table_name) = LOWER(?)
                      AND non_unique = 0
                      AND UPPER(index_name) <> 'PRIMARY'
                    GROUP BY index_name
                    HAVING COUNT(*) = 1 AND MAX(LOWER(column_name)) = LOWER(?)
                    """;
            java.util.List<String> indexes = new java.util.ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, tableName);
                ps.setString(2, columnName);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        indexes.add(rs.getString(1));
                    }
                }
            }
            return indexes;
        }

        private void applyV8AddStationCoordinatesIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V8")) {
                return;
            }
            if (!tableExists(conn, "stations")) {
                return;
            }
            try (Statement stmt = conn.createStatement()) {
                if (!columnExists(conn, "stations", "latitude")) {
                    stmt.execute("ALTER TABLE stations ADD COLUMN latitude DECIMAL(10,7) NULL");
                }
                if (!columnExists(conn, "stations", "longitude")) {
                    stmt.execute("ALTER TABLE stations ADD COLUMN longitude DECIMAL(10,7) NULL");
                }
            }
            recordVersion(conn, "V8", "Add latitude and longitude coordinates to stations", "v8-stations-coordinates");
        }

        private void applyV9AddSoftDeleteAndActiveFlagIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V9")) {
                return;
            }
            java.util.List<String> softDeleteTables = java.util.List.of(
                    "system_roles", "users", "stations", "trips",
                    "bus_operators", "vehicles", "drivers", "banners"
            );
            for (String table : softDeleteTables) {
                if (!tableExists(conn, table)) {
                    continue;
                }
                try (Statement stmt = conn.createStatement()) {
                    if (!columnExists(conn, table, "deleted_at")) {
                        stmt.execute("ALTER TABLE " + table + " ADD COLUMN deleted_at TIMESTAMP NULL");
                    }
                    if (!columnExists(conn, table, "deleted_by")) {
                        stmt.execute("ALTER TABLE " + table + " ADD COLUMN deleted_by BIGINT NULL");
                    }
                }
            }

            // Tables with UNIQUE natural keys need active_flag VIRTUAL column so soft-deleted rows do not block recreation
            java.util.List<String> activeFlagTables = java.util.List.of(
                    "system_roles", "users", "stations", "trips", "bus_operators", "vehicles"
            );
            for (String table : activeFlagTables) {
                if (!tableExists(conn, table)) {
                    continue;
                }
                if (!columnExists(conn, table, "active_flag")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE " + table + " ADD COLUMN active_flag TINYINT AS (IF(deleted_at IS NULL, 1, NULL)) VIRTUAL");
                    }
                }
            }

            record UniqueRule(String table, String column, String indexName) {}
            java.util.List<UniqueRule> uniqueRules = java.util.List.of(
                    new UniqueRule("system_roles", "code", "uq_system_roles_code_active"),
                    new UniqueRule("users", "username", "uq_users_username_active"),
                    new UniqueRule("users", "email", "uq_users_email_active"),
                    new UniqueRule("stations", "code", "uq_stations_code_active"),
                    new UniqueRule("trips", "trip_code", "uq_trips_trip_code_active"),
                    new UniqueRule("bus_operators", "user_id", "uq_bus_operators_user_id_active"),
                    new UniqueRule("bus_operators", "tax_code", "uq_bus_operators_tax_code_active"),
                    new UniqueRule("vehicles", "plate_number", "uq_vehicles_plate_number_active")
            );
            for (UniqueRule rule : uniqueRules) {
                if (!tableExists(conn, rule.table())) {
                    continue;
                }
                for (String legacyIdx : findSingleColumnUniqueIndexes(conn, rule.table(), rule.column())) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE " + rule.table() + " DROP INDEX `" + legacyIdx + "`");
                    }
                }
                if (!indexExists(conn, rule.table(), rule.indexName())) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("CREATE UNIQUE INDEX " + rule.indexName() + " ON " + rule.table() + " (" + rule.column() + ", active_flag)");
                    }
                }
            }

            for (String table : softDeleteTables) {
                if (tableExists(conn, table)) {
                    if (!columnExists(conn, table, "deleted_at") || !columnExists(conn, table, "deleted_by")) {
                        throw new IllegalStateException("V9 verification failed: missing soft-delete columns on " + table);
                    }
                }
            }
            for (UniqueRule rule : uniqueRules) {
                if (tableExists(conn, rule.table())) {
                    if (!columnExists(conn, rule.table(), "active_flag") || !indexExists(conn, rule.table(), rule.indexName())) {
                        throw new IllegalStateException("V9 verification failed: missing active_flag or index " + rule.indexName() + " on " + rule.table());
                    }
                }
            }
            recordVersion(conn, "V9", "Add soft-delete columns and active_flag composite unique indexes", "v9-soft-delete-active-flag");
            log.info("[DB MIGRATION] Recorded V9 migration in schema_version_history");
        }

        /**
         * V10: Mở rộng bảng `admin_audit_logs` phục vụ Activity/Audit Log đa vai trò (ADMIN/OPERATOR/CUSTOMER),
         * lưu diff_json (before/after) và cấu hình retention mặc định 3 ngày trong system_settings.
         */
        private void applyV10ExtendAdminAuditLogsIfAbsent(Connection conn) throws Exception {
            if (isVersionApplied(conn, "V10")) {
                return;
            }
            if (tableExists(conn, "admin_audit_logs")) {
                if (!columnExists(conn, "admin_audit_logs", "actor_scope")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE admin_audit_logs ADD COLUMN actor_scope VARCHAR(20) NOT NULL DEFAULT 'ADMIN' AFTER actor_roles");
                    }
                }
                if (!columnExists(conn, "admin_audit_logs", "diff_json")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("ALTER TABLE admin_audit_logs ADD COLUMN diff_json TEXT NULL AFTER summary_json");
                    }
                }
                if (!indexExists(conn, "admin_audit_logs", "idx_audit_scope_created")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("CREATE INDEX idx_audit_scope_created ON admin_audit_logs (actor_scope, created_at)");
                    }
                }
                if (!indexExists(conn, "admin_audit_logs", "idx_audit_user_scope_created")) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("CREATE INDEX idx_audit_user_scope_created ON admin_audit_logs (actor_user_id, actor_scope, created_at)");
                    }
                }
                if (!columnExists(conn, "admin_audit_logs", "actor_scope")
                        || !columnExists(conn, "admin_audit_logs", "diff_json")) {
                    throw new IllegalStateException("V10 verification failed: missing actor_scope or diff_json on admin_audit_logs");
                }
            }
            if (tableExists(conn, "system_settings")) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO system_settings (setting_key, setting_value, description) " +
                                "SELECT 'AUDIT_LOG_RETENTION_DAYS', '3', 'Số ngày lưu trữ nhật ký hoạt động hệ thống (1-90 ngày)' " +
                                "WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'AUDIT_LOG_RETENTION_DAYS')")) {
                    ps.executeUpdate();
                }
            }
            recordVersion(conn, "V10", "Extend admin_audit_logs with actor_scope, diff_json and retention default", "v10-audit-log-multiscope");
            log.info("[DB MIGRATION] Applied V10: Extended admin_audit_logs and seeded AUDIT_LOG_RETENTION_DAYS=3");
        }

        private boolean isVersionApplied(Connection conn, String version) throws Exception {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM schema_version_history WHERE version = ? AND success = TRUE")) {
                ps.setString(1, version);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && rs.getInt(1) > 0;
                }
            }
        }

        private boolean tableExists(Connection conn, String tableName) throws Exception {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND LOWER(table_name) = LOWER(?)")) {
                ps.setString(1, tableName);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && rs.getInt(1) > 0;
                }
            }
        }

        private boolean columnExists(Connection conn, String tableName, String columnName) throws Exception {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND LOWER(table_name) = LOWER(?) AND LOWER(column_name) = LOWER(?)")) {
                ps.setString(1, tableName);
                ps.setString(2, columnName);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() && rs.getInt(1) > 0;
                }
            }
        }

        private void recordVersion(Connection conn, String version, String description, String checksum) throws Exception {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO schema_version_history (version, description, checksum, success) VALUES (?, ?, ?, TRUE)")) {
                ps.setString(1, version);
                ps.setString(2, description);
                ps.setString(3, checksum);
                ps.executeUpdate();
            }
        }
    }
}
