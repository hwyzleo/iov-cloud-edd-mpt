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
 * CRM 预约试驾管理菜单与权限迁移集成测试（V36，MKT-CRM-DSN-CR-001 §8）。
 * <p>
 * 在「本地 MySQL + 既有迁移链 V1～V35」基础上执行 V36，校验：
 * 新增一级目录「CRM」、3 个二级页面（预约试驾/试驾车资源/时段配额）与 mkt:crm:manage 按钮权限点，
 * 角色 1/100 兜底授权，且迁移可重复执行。
 *
 * @author hwyz_leo
 */
class MktCrmMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_MENU_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_MENU_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_crm_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过 CRM 菜单迁移集成测试");
    }

    @Test
    @DisplayName("V36 新增 CRM 一级目录、3 个页面与 mkt:crm:manage 按钮，授权角色 1/100 且可重复执行")
    void migrateCrmMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("1");
            seedBaseRoot();
            migrateTo("35");
            seedRoles();

            migrateTo("36");

            long crmRoot = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'crm'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + crmRoot
                    + " AND menu_name = 'CRM' AND menu_name_en = 'CRM'"
                    + " AND menu_type = 'M' AND icon = 'customer'")).isEqualTo(1);

            long appointmentPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE component = 'crm/appointment/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appointmentPage
                    + " AND parent_id = " + crmRoot + " AND menu_name = '预约试驾'"
                    + " AND menu_name_en = 'Test Drive Appointments'"
                    + " AND menu_type = 'C' AND path = 'appointment'"
                    + " AND perms = 'mkt:crm:query' AND icon = 'list'")).isEqualTo(1);

            long vehiclePage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE component = 'crm/vehicle/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + vehiclePage
                    + " AND parent_id = " + crmRoot + " AND menu_name = '试驾车资源'"
                    + " AND menu_name_en = 'Test Drive Vehicles'"
                    + " AND menu_type = 'C' AND path = 'vehicle'"
                    + " AND perms = 'mkt:crm:query' AND icon = 'vehicle'")).isEqualTo(1);

            long slotPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE component = 'crm/slot/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + slotPage
                    + " AND parent_id = " + crmRoot + " AND menu_name = '时段配额'"
                    + " AND menu_name_en = 'Test Drive Slots'"
                    + " AND menu_type = 'C' AND path = 'slot'"
                    + " AND perms = 'mkt:crm:query' AND icon = 'time-range'")).isEqualTo(1);

            // 按钮：挂在预约试驾页面下，权限标识与后端 @RequiresPermissions 一致
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + appointmentPage
                    + " AND menu_type = 'F' AND perms = 'mkt:crm:manage'"
                    + " AND menu_name_en = 'Test Drive Management'")).isEqualTo(1);

            // 角色 1/100 获得 5 个节点：目录 + 3 页面 + 1 按钮
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + crmRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + appointmentPage + "," + vehiclePage + "," + slotPage + ")"))
                        .isEqualTo(3);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:crm:%')"))
                        .isEqualTo(4);
            }
            // 普通角色（2）不自动获得新 CRM 模块
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE path = 'crm'"
                    + " OR component LIKE 'crm/%' OR perms LIKE 'mkt:crm:%')")).isZero();

            // 重复执行不产生重复菜单/授权
            migrateTo("36");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'crm'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE component LIKE 'crm/%'")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:crm:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE path = 'crm'"
                    + " OR component LIKE 'crm/%' OR perms LIKE 'mkt:crm:%')")).isEqualTo(5);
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
