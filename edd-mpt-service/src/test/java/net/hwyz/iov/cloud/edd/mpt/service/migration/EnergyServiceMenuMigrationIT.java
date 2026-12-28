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
 * 能源服务菜单与权限迁移集成测试（V40，EDD-MPT-REQ-CR-006 / EDD-MPT-DSN-CR-006）。
 * <p>
 * 先迁移到 V39 并预置「车联管理」目录、角色与既有授权，再执行 V40，校验：
 * 车联管理下新增「能源服务」目录、4 个页面与 25 个按钮（共 30 节点、29 条 iov:es:* 权限码），
 * admin(1)/SuperUser(100) 兜底授权 30 节点，无关角色不扩权、既有授权不丢失，且脚本可重复执行。
 * <p>
 * 关于无权限访问拦截：本仓库无能源服务后端 Controller（接口属 IOV-ES 属主服务），
 * 后端权限校验由框架 {@code @RequiresPermissions} 统一拦截；本测试校验菜单/按钮权限点与角色授权关系。
 *
 * @author hwyz_leo
 */
class EnergyServiceMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_ES_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_ES_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_energy_service_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V40__energy_service_menu_permissions.sql";

    private static final String ALL_29_PERMS = "'iov:es:station:list','iov:es:station:query',"
            + "'iov:es:station:add','iov:es:station:edit','iov:es:station:publish',"
            + "'iov:es:station:offline','iov:es:station:delete',"
            + "'iov:es:pile:list','iov:es:pile:query','iov:es:pile:add','iov:es:pile:edit',"
            + "'iov:es:pile:enable','iov:es:pile:disable','iov:es:pile:delete',"
            + "'iov:es:gun:list','iov:es:gun:query','iov:es:gun:add','iov:es:gun:edit',"
            + "'iov:es:gun:enable','iov:es:gun:disable','iov:es:gun:delete',"
            + "'iov:es:gunStatus:list','iov:es:gunStatus:edit',"
            + "'iov:es:price:query','iov:es:price:edit',"
            + "'iov:es:source:list','iov:es:source:add','iov:es:source:edit',"
            + "'iov:es:log:query'";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过能源服务菜单迁移集成测试");
    }

    @Test
    @DisplayName("V40 新增能源服务目录/4 页面/25 按钮与 29 条权限码，授权 1/100 且可重复执行")
    void migrateEnergyServiceMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("39");
            long iovId = seedLegacyMenusAndRoles();
            long legacyMenuId = legacyMenuId();

            int role1LegacyBefore = count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1 AND menu_id = "
                    + legacyMenuId);
            assertThat(role1LegacyBefore).isEqualTo(1);

            migrateTo("40");

            long esRoot = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + iovId
                    + " AND path = 'es'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + esRoot
                    + " AND parent_id = " + iovId
                    + " AND menu_name = '能源服务' AND menu_name_en = 'Energy Service'"
                    + " AND menu_type = 'M' AND path = 'es'"
                    + " AND visible = '0' AND status = '0'"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND create_by = 'admin'")).isEqualTo(1);

            long stationPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + esRoot
                    + " AND path = 'station'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + stationPage
                    + " AND menu_name = '站点管理' AND menu_type = 'C'"
                    + " AND component = 'iov/es/station/index'"
                    + " AND perms = 'iov:es:station:list' AND order_num = 1")).isEqualTo(1);

            long gunStatusPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + esRoot
                    + " AND path = 'gun-status'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + gunStatusPage
                    + " AND menu_name = '枪状态管理' AND menu_type = 'C'"
                    + " AND component = 'iov/es/gunStatus/index'"
                    + " AND perms = 'iov:es:gunStatus:list' AND order_num = 2")).isEqualTo(1);

            long sourcePage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + esRoot
                    + " AND path = 'source'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + sourcePage
                    + " AND menu_name = '来源管理' AND menu_type = 'C'"
                    + " AND component = 'iov/es/source/index'"
                    + " AND perms = 'iov:es:source:list' AND order_num = 3")).isEqualTo(1);

            long logPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + esRoot
                    + " AND path = 'log'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + logPage
                    + " AND menu_name = '操作记录' AND menu_type = 'C'"
                    + " AND component = 'iov/es/log/index'"
                    + " AND perms = 'iov:es:log:query' AND order_num = 4")).isEqualTo(1);

            // 4 个页面（C）与 25 个按钮（F）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms IN (" + ALL_29_PERMS + ")")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + ALL_29_PERMS + ")")).isEqualTo(25);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + stationPage
                    + " AND menu_type = 'F' AND perms LIKE 'iov:es:%'")).isEqualTo(22);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + gunStatusPage
                    + " AND menu_type = 'F' AND perms LIKE 'iov:es:%'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + sourcePage
                    + " AND menu_type = 'F' AND perms LIKE 'iov:es:%'")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + logPage
                    + " AND menu_type = 'F' AND perms LIKE 'iov:es:%'")).isZero();

            // 29 条权限码全部唯一存在，且合计 30 个节点（1 目录 + 4 页面 + 25 按钮）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_29_PERMS + ")"))
                    .isEqualTo(29);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms LIKE 'iov:es:%'"))
                    .isEqualTo(29);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + esRoot
                    + " OR perms LIKE 'iov:es:%'")).isEqualTo(30);

            // 价格查询/维护为两个独立按钮，均归属站点管理页
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + stationPage
                    + " AND menu_type = 'F' AND perms IN ('iov:es:price:query','iov:es:price:edit')"))
                    .isEqualTo(2);

            // 超级管理员（1）/超级用户（100）兜底：目录 + 4 页面 + 25 按钮（共 30 节点）
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + esRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + esRoot + " OR m.perms LIKE 'iov:es:%')")).isEqualTo(30);
            }

            // 既有授权不丢失；无关角色不扩权
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1 AND menu_id = "
                    + legacyMenuId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3 AND menu_id = "
                    + legacyMenuId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3 AND menu_id IN"
                    + " (SELECT menu_id FROM sys_menu WHERE menu_id = " + esRoot
                    + " OR perms LIKE 'iov:es:%')")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            // 幂等：直接重放 V40 SQL 脚本两次，菜单/权限码/授权记录数均不增长
            int menuCountAfterV40 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV40 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(readMigrationSql());
            executeSqlScript(readMigrationSql());
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV40);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV40);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + iovId
                    + " AND path = 'es'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + esRoot
                    + " AND path IN ('station','gun-status','source','log')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'iov:es:%'")).isEqualTo(29);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + esRoot
                    + " OR perms LIKE 'iov:es:%'")).isEqualTo(30);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1 AND menu_id IN"
                    + " (SELECT menu_id FROM sys_menu WHERE menu_id = " + esRoot
                    + " OR perms LIKE 'iov:es:%')")).isEqualTo(30);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100 AND menu_id IN"
                    + " (SELECT menu_id FROM sys_menu WHERE menu_id = " + esRoot
                    + " OR perms LIKE 'iov:es:%')")).isEqualTo(30);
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
     * 预置「车联管理」目录、既有子菜单与角色：
     * role 1 超级管理员、role 100 超级用户、role 2 无关角色（无授权）、
     * role 3 既有角色（仅授权既有子菜单，不应获得任何 iov:es:* 节点）。
     *
     * @return 车联管理目录 menu_id
     */
    private long seedLegacyMenusAndRoles() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD)) {
            long iovId = insertMenu(connection, 0L, "车联管理", "iov", null, "M", "");
            long legacyId = insertMenu(connection, iovId, "既有页面", "legacy", "iov/legacy/index",
                    "C", "iov:legacy:list");
            try (Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (1, '超级管理员', 'admin', 1, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 2, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (2, '无关角色', 'unrelated', 3, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (3, '既有角色', 'legacy', 4, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, " + legacyId + ")");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (3, " + legacyId + ")");
            }
            return iovId;
        }
    }

    private long legacyMenuId() throws Exception {
        return scalar("SELECT menu_id FROM sys_menu WHERE perms = 'iov:legacy:list'");
    }

    private long insertMenu(Connection connection, Long parentId, String name, String path, String component,
                            String menuType, String perms) throws Exception {
        String sql = "INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, menu_type, "
                + "visible, status, perms, create_by, create_time) VALUES (?,?,?,?,?,?,'0','0',?,'admin',NOW())";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name);
            statement.setLong(2, parentId);
            statement.setInt(3, 1);
            statement.setString(4, path);
            statement.setString(5, component);
            statement.setString(6, menuType);
            statement.setString(7, perms);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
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
