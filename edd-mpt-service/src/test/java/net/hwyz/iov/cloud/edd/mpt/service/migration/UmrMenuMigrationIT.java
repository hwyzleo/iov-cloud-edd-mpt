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
import java.util.Arrays;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * EDD-UMR 消息触达菜单与权限迁移集成测试（V19）。
 * <p>
 * 重建 MPT 测试库并迁移至 V18，预置「数字底座」目录与角色后执行 V19，校验：
 * 消息触达目录、推送模板/推送记录页面、四个模板按钮、角色 1/100 授权，
 * 页面授权补齐上级目录，以及迁移脚本幂等可重跑。
 *
 * @author hwyz_leo
 */
class UmrMenuMigrationIT {

    private static final String MYSQL_HOST = env("UMR_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("UMR_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_umr_message_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION = "db/migration/V19__umr_message_management_menu_permissions.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过消息触达菜单迁移集成测试");
    }

    @Test
    @DisplayName("V19 新增消息触达目录、两个页面与四个按钮，授权与目录补齐且可重跑")
    void migrateUmrMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("18");
            long baseRoot = seedBaseDirectoryAndRoles();

            migrateTo("19");

            long umrRoot = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'umr'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + umrRoot
                    + " AND menu_name = '消息触达' AND menu_type = 'M' AND perms = ''")).isEqualTo(1);

            long templatePage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'template'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + templatePage
                    + " AND menu_name = '推送模板' AND menu_type = 'C'"
                    + " AND component = 'edd/umr/template/index'"
                    + " AND perms = 'umr:template:list'")).isEqualTo(1);

            long recordPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'record'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + recordPage
                    + " AND menu_name = '推送记录' AND menu_type = 'C'"
                    + " AND component = 'edd/umr/record/index'"
                    + " AND perms = 'umr:push-record:list'")).isEqualTo(1);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + templatePage
                    + " AND menu_type = 'F' AND perms LIKE 'umr:template:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + templatePage
                    + " AND perms IN ('umr:template:add','umr:template:edit',"
                    + "'umr:template:remove','umr:template:test')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + recordPage
                    + " AND menu_type = 'F'")).isZero();

            // 角色 1/100 兜底：目录 + 两个页面 + 四个按钮
            assertThat(grantedUmrMenus(1L, umrRoot, templatePage, recordPage)).isEqualTo(7);
            assertThat(grantedUmrMenus(100L, umrRoot, templatePage, recordPage)).isEqualTo(7);
            // 普通角色不自动获得页面与按钮
            assertThat(grantedUmrMenus(2L, umrRoot, templatePage, recordPage)).isZero();

            // 既有营销/内容菜单不受影响
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:explore:%'")).isEqualTo(5);

            // 显式授予普通角色推送模板页面后，重跑脚本应补齐上级目录且不产生重复
            execute("INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES (2, " + templatePage + ")");
            executeScript(MIGRATION);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'umr'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path IN ('template','record')")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + templatePage
                    + " AND menu_type = 'F'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'umr:%'")).isEqualTo(6);
            assertThat(grantedUmrMenus(2L, umrRoot, templatePage, recordPage)).isEqualTo(2);
            assertThat(grantedUmrMenus(1L, umrRoot, templatePage, recordPage)).isEqualTo(7);
            assertThat(grantedUmrMenus(100L, umrRoot, templatePage, recordPage)).isEqualTo(7);
        } finally {
            dropDatabase();
        }
    }

    private int grantedUmrMenus(long roleId, long umrRoot, long templatePage, long recordPage) throws Exception {
        return count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE menu_id IN ("
                + umrRoot + "," + templatePage + "," + recordPage + ")"
                + " OR parent_id IN (" + templatePage + "," + recordPage + "))");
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
     * 预置「数字底座」目录与角色：1 超级管理员、100 超级用户、2 内容运营（已授权数字底座）。
     */
    private long seedBaseDirectoryAndRoles() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD)) {
            long baseRoot = insertMenu(connection, 0L, "数字底座", "digital-base", null, "M", "");
            try (Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (1, '超级管理员', 'admin', 1, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 2, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                        + "create_by, create_time) VALUES (2, '内容运营', 'content', 3, '0', 'admin', NOW())");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + baseRoot + ")");
            }
            return baseRoot;
        }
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

    /**
     * 手工执行迁移脚本内容，用于验证幂等与目录补齐（Flyway 已到达 V19 后不会再执行同版本）。
     */
    private void executeScript(String resource) throws Exception {
        String source;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertThat(input).as("迁移脚本应存在: " + resource).isNotNull();
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        String statements = Arrays.stream(source.split("\n"))
                .filter(line -> !line.trim().startsWith("--"))
                .collect(Collectors.joining("\n"));
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD)) {
            for (String sql : statements.split(";")) {
                if (sql.isBlank()) {
                    continue;
                }
                try (Statement statement = connection.createStatement()) {
                    statement.execute(sql);
                }
            }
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

    private void execute(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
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
