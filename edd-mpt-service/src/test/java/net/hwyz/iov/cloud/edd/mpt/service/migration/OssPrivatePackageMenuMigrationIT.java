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
 * EDD-OSS 私有资源包菜单迁移集成测试（V22，EDD-OSS-DSN-CR-005 §8.2）。
 * <p>
 * 先迁移到 V21（既有「数字底座 → 对象存储」目录与图片/视频页面），再迁移 V22，校验：
 * 在对象存储目录下新增「私有资源包」页面及其三个按钮权限，角色 1/100 自动获得授权，
 * 且迁移可重复执行。
 *
 * @author hwyz_leo
 */
class OssPrivatePackageMenuMigrationIT {

    private static final String MYSQL_HOST = env("OSS_MENU_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("OSS_MENU_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_oss_private_package_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过私有资源包菜单迁移集成测试");
    }

    @Test
    @DisplayName("V22 在对象存储目录下新增私有资源包页面与权限，角色 1/100 自动授权且可重复执行")
    void migrateOssPrivatePackageMenus() throws Exception {
        recreateDatabase();
        try {
            // 先建基础表并预置「数字底座」，使 V5/V21 能把对象存储页面挂到该目录下
            migrateTo("1");
            seedBaseRoot();
            migrateTo("21");
            seedRoles();

            migrateTo("22");

            long ossDir = scalar("SELECT menu_id FROM sys_menu WHERE path = 'oss' AND menu_type = 'M'");
            long privatePackagePage = scalar("SELECT menu_id FROM sys_menu "
                    + "WHERE component = 'edd/oss/privatePackage/index'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + privatePackagePage
                    + " AND parent_id = " + ossDir + " AND menu_name = '私有资源包'"
                    + " AND menu_type = 'C' AND path = 'ossPrivatePackage'"
                    + " AND perms = 'oss:private-package:list' AND visible = '0' AND status = '0'"))
                    .isEqualTo(1);

            // 按钮权限 3 个，且全部挂在私有资源包页面下
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + privatePackagePage
                    + " AND menu_type = 'F' AND perms LIKE 'oss:private-package:%'")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + privatePackagePage
                    + " AND perms IN ('oss:private-package:query','oss:private-package:download',"
                    + "'oss:private-package:remove')")).isEqualTo(3);

            // 角色 1/100 自动获得页面与三个按钮（4 个节点）
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + privatePackagePage)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu "
                        + "WHERE menu_id = " + privatePackagePage + " OR parent_id = " + privatePackagePage + ")"))
                        .isEqualTo(4);
            }

            // 既有图片/视频菜单不受影响
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE component = 'edd/oss/image/index'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE component = 'edd/oss/video/index'")).isEqualTo(1);

            // 重复执行不产生重复菜单/授权
            migrateTo("22");
            assertThat(count("SELECT COUNT(*) FROM sys_menu "
                    + "WHERE component = 'edd/oss/privatePackage/index'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'oss:private-package:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'oss:private-package:%' "
                    + "OR menu_id = " + privatePackagePage + ")")).isEqualTo(4);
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
