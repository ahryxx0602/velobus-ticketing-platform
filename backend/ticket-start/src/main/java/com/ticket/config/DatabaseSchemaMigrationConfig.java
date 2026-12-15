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
