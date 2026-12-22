package net.hwyz.iov.cloud.edd.mpt.service.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 「安全 → 身份目录」菜单与权限迁移集成测试（V35，SEC-EIAM-DSN-CR-002 §13.7）。
 * <p>
 * 在「本地 MySQL + 既有迁移链 V1～V34」基础上执行 V35，校验：
 * 新增一级目录「安全」、页面「身份目录」与 4 个按钮权限点（security:identity:*），
 * 角色 1/2/100 获得目录+页面+4 按钮授权，且迁移可重复执行。
 *
 * @author hwyz_leo
 */
class SecurityIdentityMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_MENU_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_MENU_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_security_identity_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过身份目录菜单迁移集成测试");
    }

    @Test
    @DisplayName("V35 新增安全/身份目录菜单与 security:identity:* 权限点，授权角色 1/2/100 且可重复执行")
    void migrateSecurityIdentityMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("1");
            seedBaseRoot();
            migrateTo("34");
            seedRoles();

            migrateTo("35");

            long securityDir = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'security'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + securityDir
                    + " AND menu_name = '安全' AND menu_name_en = 'Security'"
                    + " AND menu_type = 'M' AND icon = 'lock'")).isEqualTo(1);

            long identityPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE component = 'security/identity/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + identityPage
                    + " AND parent_id = " + securityDir + " AND menu_name = '身份目录'"
                    + " AND menu_type = 'C' AND path = 'identity'"
                    + " AND perms = 'security:identity:list' AND icon = 'peoples'")).isEqualTo(1);

            // 4 个按钮：均挂在身份目录页面下，权限标识一一对应
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + identityPage
                    + " AND menu_type = 'F' AND perms LIKE 'security:identity:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + identityPage
                    + " AND perms IN ('security:identity:resetPassword','security:identity:enable',"
                    + "'security:identity:disable','security:identity:unlock')")).isEqualTo(4);

            // 角色 1/2/100 获得 6 个节点：目录 + 页面 + 4 按钮
            for (long roleId : new long[]{1L, 2L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + securityDir)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + identityPage)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'security:identity:%')"))
                        .isEqualTo(5);
            }

            // 重复执行不产生重复菜单/授权
            migrateTo("35");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'security'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE component = 'security/identity/index'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'security:identity:%'"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'security:identity:%')"))
                    .isEqualTo(5);
        } finally {
            dropDatabase();
        }
    }

    private void migrateTo(String version) {
        var configuration = Flyway.configure()
                .dataSource(URL, USER, PASSWORD)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true);
        if (version != null) {
            configuration.target(MigrationVersion.fromVersion(version));
        }
        configuration.load().migrate();
    }

    private void seedBaseRoot() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, "
                    + "query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, "
                    + "create_by, create_time) VALUES (2000, '数字底座', 0, 40, 'edd', NULL, NULL, '', 1, 0, "
                    + "'M', '0', '0', '', 'iov', 'admin', NOW())");
        }
    }

    private void seedRoles() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (1, '超级管理员', 'admin', 1, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (2, '普通角色', 'common', 2, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 3, '0', 'admin', NOW())");
        }
    }

    private long scalar(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).as("查询应有结果: " + sql).isTrue();
            return resultSet.getLong(1);
        }
    }

    private int count(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private static boolean reachable() {
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress(MYSQL_HOST, Integer.parseInt(MYSQL_PORT)), 1000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private void recreateDatabase() throws Exception {
        try (Connection connection = DriverManager.getConnection(HOST + PARAMS, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + DATABASE);
            statement.execute("CREATE DATABASE " + DATABASE + " DEFAULT CHARSET utf8mb4");
        }
    }

    private void dropDatabase() {
        try (Connection connection = DriverManager.getConnection(HOST + PARAMS, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + DATABASE);
        } catch (Exception ignored) {
            // 清理失败不影响测试结论
        }
    }
}
