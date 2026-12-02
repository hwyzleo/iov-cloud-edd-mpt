package net.hwyz.iov.cloud.edd.mpt.service.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * EDD-OSS 对象存储菜单拆分迁移集成测试（V21，EDD-OSS-DSN-CR-004 §43）。
 * <p>
 * 先迁移到 V20（既有「数字底座 → 对象存储管理」图片页），再迁移 V21，校验：
 * 新增「对象存储」目录并在其下拆分为「图片管理」「视频管理」，补齐图片/视频按钮权限，
 * 角色 1/100 自动获得授权，且迁移可重复执行。
 *
 * @author hwyz_leo
 */
class OssVideoMenuMigrationIT {

    private static final String MYSQL_HOST = env("OSS_MENU_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("OSS_MENU_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_oss_menu_split_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过对象存储菜单拆分迁移集成测试");
    }

    @Test
    @DisplayName("V21 将对象存储拆分为目录+图片管理+视频管理，补齐权限且可重复执行")
    void migrateOssMenus() throws Exception {
        recreateDatabase();
        try {
            // 先建基础表并预置「数字底座」，使 V5 能把图片页挂到该目录下
            migrateTo("1");
            seedBaseRoot();
            migrateTo("20");
            long baseRoot = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'edd'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'ossImage' AND menu_name = '对象存储管理'")).isEqualTo(1);
            seedRoles();

            migrateTo("21");

            long ossDir = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'oss' AND menu_type = 'M'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + ossDir
                    + " AND menu_name = '对象存储'")).isEqualTo(1);

            long imagePage = scalar("SELECT menu_id FROM sys_menu WHERE component = 'edd/oss/image/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + imagePage
                    + " AND parent_id = " + ossDir + " AND menu_name = '图片管理'"
                    + " AND menu_type = 'C' AND path = 'ossImage'")).isEqualTo(1);

            long videoPage = scalar("SELECT menu_id FROM sys_menu WHERE component = 'edd/oss/video/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + videoPage
                    + " AND parent_id = " + ossDir + " AND menu_name = '视频管理'"
                    + " AND menu_type = 'C' AND path = 'ossVideo'"
                    + " AND perms = 'oss:video:list'")).isEqualTo(1);

            // 图片页按钮：既有 3 个 + 补齐上传/编辑/替换 = 6
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + imagePage
                    + " AND menu_type = 'F' AND perms LIKE 'oss:image:%'")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + imagePage
                    + " AND perms IN ('oss:image:upload','oss:image:edit','oss:image:replace')")).isEqualTo(3);

            // 视频页按钮 4 个，且全部挂在视频管理页下
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + videoPage
                    + " AND menu_type = 'F' AND perms LIKE 'oss:video:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + videoPage
                    + " AND perms IN ('oss:video:query','oss:video:preview',"
                    + "'oss:video:remove','oss:video:upload')")).isEqualTo(4);

            // 角色 1/100 自动获得目录、两个页面与全部按钮（12 个 oss:% 权限节点）
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + ossDir)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + videoPage)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'oss:%')"))
                        .isEqualTo(12);
            }

            // 重复执行不产生重复菜单/授权
            migrateTo("21");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'oss' AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE component = 'edd/oss/video/index'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'oss:%'")).isEqualTo(12);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'oss:%')"))
                    .isEqualTo(12);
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
                    + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 2, '0', 'admin', NOW())");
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
