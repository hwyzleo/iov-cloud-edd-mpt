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
 * CRM 菜单归入「营销管理」迁移集成测试（V37，MKT-CRM-DSN-CR-001 菜单层级修正）。
 * <p>
 * 在「本地 MySQL + 既有迁移链 V1～V36」基础上执行 V37，校验：
 * CRM 目录由一级目录调整为「营销管理」的二级目录，CRM 下 3 个页面与按钮父级、
 * 权限标识不变，已拥有 CRM 权限的角色补齐「营销管理」授权，且迁移可重复执行。
 *
 * @author hwyz_leo
 */
class MktCrmMenuUnderMarketingMigrationIT {

    private static final String MYSQL_HOST = env("MPT_MENU_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_MENU_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_crm_menu_marketing_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过 CRM 菜单层级迁移集成测试");
    }

    @Test
    @DisplayName("V37 将 CRM 目录移入营销管理下，页面/按钮与授权保持，且可重复执行")
    void migrateCrmMenuUnderMarketing() throws Exception {
        recreateDatabase();
        try {
            migrateTo("1");
            seedBaseRoot();
            migrateTo("35");
            seedRoles();

            // 模拟 V36 执行后的状态：CRM 为一级目录，角色 1/100 已获授权
            migrateTo("36");

            long marketingRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing'");
            long crmBefore = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'crm'");
            assertThat(crmBefore).isPositive();

            migrateTo("37");

            long crmRoot = scalar("SELECT menu_id FROM sys_menu WHERE path = 'crm' AND menu_type = 'M'");
            assertThat(crmRoot).isEqualTo(crmBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + crmRoot
                    + " AND parent_id = " + marketingRoot + " AND menu_type = 'M'"
                    + " AND order_num = 6 AND icon = 'customer'")).isEqualTo(1);

            // CRM 下 3 个页面与按钮保持不变（父级仍为 CRM；按钮父级仍为预约试驾页面）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + crmRoot
                    + " AND menu_type = 'C' AND perms = 'mkt:crm:query'"
                    + " AND component IN ('crm/appointment/index','crm/vehicle/index','crm/slot/index')"))
                    .isEqualTo(3);
            long appointmentPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE component = 'crm/appointment/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + appointmentPage
                    + " AND menu_type = 'F' AND perms = 'mkt:crm:manage'")).isEqualTo(1);

            // 角色 1/100 同时拥有营销管理目录与 CRM 菜单树
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + marketingRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + crmRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:crm:%')"))
                        .isEqualTo(4);
            }

            // 重复执行不产生重复或改变层级
            migrateTo("37");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'crm' AND menu_type = 'M'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + crmRoot
                    + " AND parent_id = " + marketingRoot)).isEqualTo(1);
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
