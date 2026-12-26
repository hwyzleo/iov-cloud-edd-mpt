package net.hwyz.iov.cloud.edd.mpt.service.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MKT-CMS 服务页管理菜单迁移至「营销管理 / App运营」集成测试（V39，EDD-MPT-DSN-CR-005 后续修正）。
 * <p>
 * 先迁移到 V38（服务页管理位于营销管理 / 内容管理下），预置角色与授权后迁移 V39，校验：
 * 服务页管理页面移动到 App运营目录下且 order_num=2（探索页管理仍为 order_num=1），
 * 页面 menu_id、4 个 F 按钮父级与权限码均不变，内容管理下不再有服务页；
 * 拥有服务页页面/权限的角色与超管/超用补齐 App运营目录授权、既有授权不被回收、无关角色不扩权；
 * 直接重放 V39 SQL 与再次 Flyway migrate 均保持幂等。
 *
 * @author hwyz_leo
 */
class MktCmsServiceAppOperationMenuMigrationIT {

    private static final String MYSQL_HOST = env("MKT_CMS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MKT_CMS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_mkt_cms_service_app_operation_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V39__mkt_cms_service_move_to_app_operation.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过服务页 App运营菜单迁移集成测试");
    }

    @Test
    @DisplayName("V39 将服务页管理迁移至 App运营目录并补齐授权，且可重复执行")
    void migrateServiceToAppOperation() throws Exception {
        recreateDatabase();
        try {
            migrateTo("38");

            long marketingId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing'");
            long contentId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + marketingId
                    + " AND path = 'content'");
            long appOperationId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + marketingId
                    + " AND path = 'app-operation' AND menu_type = 'M'");
            long exploreId = scalar("SELECT menu_id FROM sys_menu WHERE menu_type = 'C' AND path = 'explore'");
            long serviceId = scalar("SELECT menu_id FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms = 'mkt:cms:service:query'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + contentId + " AND path = 'service'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND perms LIKE 'mkt:cms:service:%'")).isEqualTo(4);

            seedRolesAndGrants(contentId, exploreId, serviceId, appOperationId);

            int role2ExploreGrants = count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2");
            int role3ExploreGrantsBefore = count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = 3 AND m.perms LIKE 'mkt:cms:explore:%'");
            int role3GrantsBefore = count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3");
            int role4GrantsBefore = count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4");
            assertThat(role3ExploreGrantsBefore).isEqualTo(5);
            assertThat(role4GrantsBefore).isEqualTo(5);

            migrateTo("39");

            // 1. 最终菜单树：营销管理 → App运营 → 服务页管理（order_num=2），探索页管理保持 order_num=1
            long appOperationIdAfter = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M'");
            assertThat(appOperationIdAfter).isEqualTo(appOperationId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND parent_id = " + marketingId
                    + " AND menu_name = 'App运营' AND menu_type = 'M'"
                    + " AND path = 'app-operation'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'app-operation'"
                    + " AND menu_type = 'M'")).isEqualTo(1);

            long serviceIdAfter = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE perms = 'mkt:cms:service:query' AND menu_type = 'C'");
            assertThat(serviceIdAfter).isEqualTo(serviceId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + appOperationId
                    + " AND order_num = 2"
                    + " AND menu_name = '服务页管理'"
                    + " AND path = 'service'"
                    + " AND menu_type = 'C'"
                    + " AND component = 'cms/service/index'"
                    + " AND perms = 'mkt:cms:service:query'"
                    + " AND icon = 'guide'"
                    + " AND update_by = 'admin'"
                    + " AND update_time IS NOT NULL")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + exploreId
                    + " AND parent_id = " + appOperationId
                    + " AND order_num = 1"
                    + " AND menu_name = '探索页管理'"
                    + " AND path = 'explore'"
                    + " AND perms = 'mkt:cms:explore:query'")).isEqualTo(1);

            // 内容管理下不再有服务页；全表 path='service' 的唯一一条挂在 App运营下
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + contentId
                    + " AND path = 'service'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'service'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'service'"
                    + " AND parent_id = " + appOperationId)).isEqualTo(1);

            // 2. 按钮：服务页下 4 个 F 按钮 parent_id 仍=服务页管理，权限码仍 5 条（含页面 query）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND perms IN ('mkt:cms:service:add','mkt:cms:service:edit',"
                    + "'mkt:cms:service:publish','mkt:cms:service:offline')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND perms LIKE 'mkt:cms:service:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(5);

            // 3. 授权：role 2/3/4 及 role 1/100 均有 App运营目录授权
            for (long roleId : new long[]{1L, 2L, 3L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + appOperationId)).as("role " + roleId + " App运营授权")
                        .isEqualTo(1);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4"
                    + " AND menu_id = " + appOperationId)).isEqualTo(1);

            // 既有服务页/按钮/内容管理/探索页授权未被回收
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(role2ExploreGrants + 1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + contentId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + serviceId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F')")).isEqualTo(4);

            // role 3（探索页角色）：原 explore 授权数不变，未新增/回收任何授权记录（App运营为 V18 既有授权）
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = 3 AND m.perms LIKE 'mkt:cms:explore:%'"))
                    .isEqualTo(role3ExploreGrantsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3")).isEqualTo(role3GrantsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id = " + exploreId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE parent_id = " + exploreId
                    + " AND menu_type = 'F')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id = " + serviceId)).isZero();

            // role 4（服务页角色）：原服务页及按钮授权保留，仅补齐 App运营目录
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4")).isEqualTo(role4GrantsBefore + 1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4"
                    + " AND menu_id = " + serviceId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F')")).isEqualTo(4);

            // role 5（无关角色）：无服务页、无 App运营授权
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 5")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 5"
                    + " AND (menu_id = " + appOperationId
                    + " OR menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'))"))
                    .isZero();

            // 4. 幂等：直接重放 V39 SQL + 再次 Flyway migrate，菜单与授权记录数不变
            int menuCountAfterV39 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV39 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(readMigrationSql());
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV39);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV39);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'app-operation'"
                    + " AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'service'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + appOperationId + " AND order_num = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + appOperationId)).isEqualTo(1);

            migrateTo("39");
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV39);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV39);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'service'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + appOperationId + " AND order_num = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = 3 AND m.perms LIKE 'mkt:cms:explore:%'"))
                    .isEqualTo(role3ExploreGrantsBefore);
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

    /**
     * 在 V38 完成后预置角色：
     * role 1 超级管理员、role 100 超级用户；
     * role 2 内容运营：拥有内容管理目录 + V38 产生的服务页页面及 4 个按钮；
     * role 3 探索页角色：仅拥有探索页页面/4 个按钮 + V18 既有的 App运营目录授权（不含服务页权限）；
     * role 4 服务页角色：仅拥有服务页页面及 4 个按钮（通过 mkt:cms:service:% 权限定位）；
     * role 5 无关角色：不授权任何菜单。
     */
    private void seedRolesAndGrants(long contentId, long exploreId, long serviceId, long appOperationId)
            throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (1, '超级管理员', 'admin', 1, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 2, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (2, '内容运营', 'content', 3, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (3, '探索页角色', 'explore', 4, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (4, '服务页角色', 'service', 5, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (5, '无关角色', 'unrelated', 6, '0', 'admin', NOW())");

            try (PreparedStatement prepared = connection.prepareStatement(
                    "INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)")) {
                // role 2：内容管理目录 + 服务页页面
                prepared.setLong(1, 2L);
                prepared.setLong(2, contentId);
                prepared.executeUpdate();
                prepared.setLong(1, 2L);
                prepared.setLong(2, serviceId);
                prepared.executeUpdate();
                // role 4：服务页页面
                prepared.setLong(1, 4L);
                prepared.setLong(2, serviceId);
                prepared.executeUpdate();
                // role 3：V18 既有的 App运营目录授权
                prepared.setLong(1, 3L);
                prepared.setLong(2, appOperationId);
                prepared.executeUpdate();
            }
            // role 2/4 拥有服务页全部 4 个按钮（mkt:cms:service:%）
            for (long roleId : new long[]{2L, 4L}) {
                statement.executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id)"
                        + " SELECT " + roleId + ", menu_id FROM sys_menu WHERE parent_id = " + serviceId
                        + " AND menu_type = 'F'");
            }
            // role 3：探索页页面及 4 个按钮
            statement.executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id)"
                    + " SELECT 3, menu_id FROM sys_menu WHERE menu_id = " + exploreId
                    + " OR (parent_id = " + exploreId + " AND menu_type = 'F')");
        }
    }

    private String readMigrationSql() throws Exception {
        try (InputStream inputStream = getClass().getResourceAsStream(MIGRATION_SQL)) {
            assertThat(inputStream).as("classpath 迁移脚本应存在: " + MIGRATION_SQL).isNotNull();
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void executeSqlScript(String script) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute(script);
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
