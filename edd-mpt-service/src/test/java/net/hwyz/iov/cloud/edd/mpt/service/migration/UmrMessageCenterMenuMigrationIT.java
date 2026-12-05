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
 * EDD-UMR 消息中心菜单与权限迁移集成测试（V25）。
 * <p>
 * 重建 MPT 测试库并迁移至 V18，预置「数字底座」目录与角色后迁移至 V24，
 * 再执行 V25，校验：消息分类/消息管理/发送记录三个页面、七个按钮、
 * 角色 1/100 兜底授权、既有「消息触达」角色自动获得新页面，以及脚本幂等可重跑。
 *
 * @author hwyz_leo
 */
class UmrMessageCenterMenuMigrationIT {

    private static final String MYSQL_HOST = env("UMR_MSG_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("UMR_MSG_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_umr_message_center_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION = "db/migration/V25__umr_message_center_menu_permissions.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过消息中心菜单迁移集成测试");
    }

    @Test
    @DisplayName("V25 新增消息分类/消息管理/发送记录三页与七个按钮，授权与目录补齐且可重跑")
    void migrateMessageCenterMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("18");
            long baseRoot = seedBaseDirectoryAndRoles();

            migrateTo("24");
            long umrRoot = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + baseRoot
                    + " AND path = 'umr'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + umrRoot
                    + " AND menu_name = '消息触达' AND menu_type = 'M'")).isEqualTo(1);
            // 模拟既有 UMR 运营角色已拥有「消息触达」目录
            execute("INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES (2, " + umrRoot + ")");

            migrateTo("25");

            long categoryPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'message-category'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + categoryPage
                    + " AND menu_name = '消息分类' AND menu_type = 'C'"
                    + " AND component = 'edd/umr/messageCategory/index'"
                    + " AND perms = 'umr:message-category:list'")).isEqualTo(1);

            long messagePage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'message'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + messagePage
                    + " AND menu_name = '消息管理' AND menu_type = 'C'"
                    + " AND component = 'edd/umr/message/index'"
                    + " AND perms = 'umr:message:list'")).isEqualTo(1);

            long recordPage = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'message-record'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + recordPage
                    + " AND menu_name = '发送记录' AND menu_type = 'C'"
                    + " AND component = 'edd/umr/messageRecord/index'"
                    + " AND perms = 'umr:message-record:list'")).isEqualTo(1);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + categoryPage
                    + " AND menu_type = 'F' AND perms LIKE 'umr:message-category:%'")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + messagePage
                    + " AND menu_type = 'F' AND perms LIKE 'umr:message:%'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + messagePage
                    + " AND perms IN ('umr:message:add','umr:message:edit',"
                    + "'umr:message:publish','umr:message:remove')")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + recordPage
                    + " AND menu_type = 'F'")).isZero();

            // V19 六个 UMR 权限点 + V25 十个（3 页面 + 7 按钮）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'umr:%'")).isEqualTo(16);
            // V19 既有页面保持
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path IN ('template','record')")).isEqualTo(2);

            // 角色 1/100：消息触达目录 + 三个页面 + 七个按钮
            assertThat(grantedMessageMenus(1L, umrRoot, categoryPage, messagePage, recordPage)).isEqualTo(11);
            assertThat(grantedMessageMenus(100L, umrRoot, categoryPage, messagePage, recordPage)).isEqualTo(11);
            // 既有「消息触达」角色自动获得三个新页面（目录 + 3 页面）
            assertThat(grantedMessageMenus(2L, umrRoot, categoryPage, messagePage, recordPage)).isEqualTo(4);
            // 未授权角色不自动获得新页面
            execute("INSERT IGNORE INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (3, '普通用户', 'common', 4, '0', 'admin', NOW())");
            assertThat(grantedMessageMenus(3L, umrRoot, categoryPage, messagePage, recordPage)).isZero();

            // 幂等重跑：不产生重复页面/按钮，授权不变
            executeScript(MIGRATION);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path IN ('message-category','message','message-record')")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'umr:%'")).isEqualTo(16);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + umrRoot
                    + " AND path = 'umr'")).isZero();
            assertThat(grantedMessageMenus(1L, umrRoot, categoryPage, messagePage, recordPage)).isEqualTo(11);
            assertThat(grantedMessageMenus(2L, umrRoot, categoryPage, messagePage, recordPage)).isEqualTo(4);
        } finally {
            dropDatabase();
        }
    }

    private int grantedMessageMenus(long roleId, long umrRoot, long categoryPage, long messagePage,
                                    long recordPage) throws Exception {
        return count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE menu_id IN ("
                + umrRoot + "," + categoryPage + "," + messagePage + "," + recordPage + ")"
                + " OR parent_id IN (" + categoryPage + "," + messagePage + "," + recordPage + "))");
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
     * 预置「数字底座」目录与角色：1 超级管理员、100 超级用户、2 消息运营（稍后授予消息触达目录）。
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
                        + "create_by, create_time) VALUES (2, '消息运营', 'message', 3, '0', 'admin', NOW())");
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
     * 手工执行迁移脚本内容，用于验证幂等与目录补齐（Flyway 已到达 V25 后不会再执行同版本）。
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
