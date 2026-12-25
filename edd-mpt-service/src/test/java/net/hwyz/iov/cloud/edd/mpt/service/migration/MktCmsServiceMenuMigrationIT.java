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
 * MKT-CMS 服务页管理菜单与权限迁移集成测试（V38，EDD-MPT-REQ-CR-005 / EDD-MPT-DSN-CR-005）。
 * <p>
 * 先迁移到 V37（营销管理 / 内容管理 / 协议管理、活动管理、文章管理），预置角色与授权后迁移 V38，校验：
 * 内容管理下新增「服务页管理」页面与 4 个按钮权限点，内容运营/探索页角色自动获得授权、
 * 无关角色不扩权、超管/超用兜底、原有 explore 授权不变，且脚本可重复执行不产生重复记录。
 * <p>
 * 关于无权限访问拦截：本仓库无服务页后端 Controller（服务页接口属 MKT-CMS 属主服务），
 * 后端权限校验由框架 {@code @RequiresPermissions} 统一拦截；仓库内也没有可复用的通用授权拦截测试
 * （现有 {@code SgwAdminWebContractTest} 仅以反射校验单个 SGW Controller 的注解），
 * 因此本测试只校验菜单/按钮权限点与角色授权关系，不新增后端权限码校验代码。
 *
 * @author hwyz_leo
 */
class MktCmsServiceMenuMigrationIT {

    private static final String MYSQL_HOST = env("MKT_CMS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MKT_CMS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_mkt_cms_service_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V38__mkt_cms_service_menu_permissions.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过服务页管理菜单迁移集成测试");
    }

    @Test
    @DisplayName("V38 新增服务页管理页面与按钮权限、补齐角色授权，且可重复执行")
    void migrateServiceMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("37");
            long marketingId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = 0 AND path = 'marketing'");
            long contentId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + marketingId
                    + " AND path = 'content'");
            long exploreId = scalar("SELECT menu_id FROM sys_menu WHERE menu_type = 'C' AND path = 'explore'");
            long articleId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + contentId
                    + " AND path = 'article'");
            seedRolesAndGrants(contentId, exploreId);

            int role3ExploreGrantsBefore = count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = 3 AND m.perms LIKE 'mkt:cms:explore:%'");
            assertThat(role3ExploreGrantsBefore).isEqualTo(5);

            migrateTo("38");

            long serviceId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + contentId
                    + " AND path = 'service'");
            // 1. 页面：内容管理下 C 类页面，字段与设计一致，排在既有页面之后
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + contentId
                    + " AND menu_name = '服务页管理'"
                    + " AND menu_name_en = 'Service Page Management'"
                    + " AND menu_type = 'C' AND path = 'service'"
                    + " AND component = 'cms/service/index'"
                    + " AND perms = 'mkt:cms:service:query'"
                    + " AND visible = '0' AND status = '0'"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND order_num = 4 AND create_by = 'admin'"
                    + " AND icon = 'guide'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + contentId
                    + " AND menu_type = 'C' AND path IN ('agreement','activity','article','service')"))
                    .isEqualTo(4);
            assertThat(articleId).isNotNull();

            // 2. 按钮：服务页下 4 个 F 按钮，全表服务域权限码共 5 条（页面 query + 4 按钮）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND perms LIKE 'mkt:cms:service:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND perms IN ('mkt:cms:service:add','mkt:cms:service:edit',"
                    + "'mkt:cms:service:publish','mkt:cms:service:offline')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F' AND order_num BETWEEN 2 AND 5")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(5);

            // 3. 角色 2（内容运营，仅预置内容管理目录）：获得服务页 + 4 按钮，并补齐营销管理目录
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + serviceId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%')"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (" + marketingId + "," + contentId + ")")).isEqualTo(2);

            // 4. 角色 3（探索页角色）：获得服务页 + 4 按钮，原 explore 授权记录不变且仍有效
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id = " + serviceId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%')"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (" + marketingId + "," + contentId + ")")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = 3 AND m.perms LIKE 'mkt:cms:explore:%'"))
                    .isEqualTo(role3ExploreGrantsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id = " + exploreId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE parent_id = " + exploreId
                    + " AND menu_type = 'F')")).isEqualTo(4);

            // 5. 角色 4（无关角色）：不获得任何服务页、内容管理或营销管理授权
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 4"
                    + " AND (menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%')"
                    + " OR menu_id IN (" + marketingId + "," + contentId + "))")).isZero();

            // 6. 超级管理员（1）与超级用户（100）兜底：服务域页面 + 4 按钮 + 内容管理/营销管理目录
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + serviceId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%')"))
                        .isEqualTo(5);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingId + "," + contentId + ")")).isEqualTo(2);
            }

            // 7. 幂等：直接重放 V38 SQL 脚本及再次 Flyway migrate，菜单/按钮/授权记录数均无增长
            int menuCountAfterV38 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV38 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(readMigrationSql());
            migrateTo("38");
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV38);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV38);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + contentId
                    + " AND path = 'service'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + serviceId
                    + " AND menu_type = 'F'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%')"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (" + marketingId + "," + contentId + ")")).isEqualTo(2);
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
     * 预置角色：
     * role 1 超级管理员、role 100 超级用户；
     * role 2 内容运营：仅授权内容管理目录（用于验证自动获得服务页并补齐营销管理目录）；
     * role 3 探索页角色：仅授权探索页页面及 4 个 explore 按钮；
     * role 4 无关角色：不授权任何菜单。
     */
    private void seedRolesAndGrants(long contentId, long exploreId) throws Exception {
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
                    + "create_by, create_time) VALUES (4, '无关角色', 'unrelated', 5, '0', 'admin', NOW())");

            try (PreparedStatement prepared = connection.prepareStatement(
                    "INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)")) {
                prepared.setLong(1, 2L);
                prepared.setLong(2, contentId);
                prepared.executeUpdate();
            }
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
