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
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 意见反馈菜单与权限迁移集成测试（V41，EDD-MPT-REQ-CR-007 / EDD-MPT-DSN-CR-007，UFR-12-010）。
 * <p>
 * 在「本地 MySQL + 既有迁移链 V1～V40」基础上预置角色与既有授权，再执行 V41，校验：
 * 营销管理 → CRM 下新增 1 个页面（意见反馈，C，mkt:crm:feedback:query）与 1 个按钮
 * （意见反馈处理，F，mkt:crm:feedback:handle），权限码集合恰为上述 2 条，中英文菜单名正确；
 * 角色 1/100 兜底获得营销管理+CRM+页面+按钮；已具 mkt:crm:query 角色获得页面与上级目录，
 * 已具 mkt:crm:manage 角色获得按钮、页面与上级目录；无关角色零新增授权、既有授权保留；
 * V41 脚本纯 DML 无 DDL，且直接重放两次无重复节点/授权。
 *
 * @author hwyz_leo
 */
class FeedbackMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_FEEDBACK_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_FEEDBACK_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_feedback_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V41__mkt_crm_feedback_menu_permissions.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过意见反馈菜单迁移集成测试");
    }

    @Test
    @DisplayName("V41 新增意见反馈页面与处理按钮、授权 1/100 并补齐 CRM 角色，幂等且无 DDL")
    void migrateFeedbackMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("1");
            seedBaseRoot();
            migrateTo("40");

            long marketingRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing'");
            long crmRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + marketingRoot + " AND path = 'crm' AND menu_type = 'M'");
            long appointmentPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + crmRoot + " AND path = 'appointment'"
                    + " AND perms = 'mkt:crm:query'");
            long crmManageBtn = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE perms = 'mkt:crm:manage' AND menu_type = 'F'");
            long legacyMenuId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'edd'");

            // V40 基线：CRM 目录下 3 个既有页面，尚无 feedback 节点与权限码
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + crmRoot
                    + " AND menu_type = 'C'")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:crm:feedback:%'")).isZero();

            seedRolesAndLegacyGrants(legacyMenuId, appointmentPage, crmManageBtn);

            migrateTo("41");

            // 1. 页面节点（C）：挂在 CRM 目录下，order_num=4，权限/组件/图标/中英文名正确
            long feedbackPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + crmRoot + " AND path = 'feedback'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + feedbackPage
                    + " AND menu_name = '意见反馈' AND menu_name_en = 'Feedback'"
                    + " AND parent_id = " + crmRoot + " AND order_num = 4"
                    + " AND path = 'feedback' AND component = 'crm/feedback/index'"
                    + " AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'C' AND visible = '0' AND status = '0'"
                    + " AND perms = 'mkt:crm:feedback:query' AND icon = 'message'"
                    + " AND create_by = 'admin'")).isEqualTo(1);

            // 2. 按钮节点（F）：挂在意见反馈页面下，order_num=1，中英文名正确
            long feedbackHandleBtn = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE perms = 'mkt:crm:feedback:handle' AND menu_type = 'F'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + feedbackHandleBtn
                    + " AND menu_name = '意见反馈处理' AND menu_name_en = 'Feedback Handle'"
                    + " AND parent_id = " + feedbackPage + " AND order_num = 1"
                    + " AND path = '' AND component IS NULL AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'F' AND visible = '0' AND status = '0'"
                    + " AND perms = 'mkt:crm:feedback:handle' AND icon = '#'"
                    + " AND create_by = 'admin'")).isEqualTo(1);

            // 3. 权限码集合恰为 query + handle 两条，1 页面 + 1 按钮，不新增 F 类 query 按钮
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:crm:feedback:%'")).isEqualTo(2);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu"
                    + " WHERE perms LIKE 'mkt:crm:feedback:%'")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN"
                    + " ('mkt:crm:feedback:query','mkt:crm:feedback:handle')")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms = 'mkt:crm:feedback:query'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms = 'mkt:crm:feedback:handle'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + feedbackPage
                    + " AND menu_type = 'F'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = 'mkt:crm:feedback:query'"
                    + " AND menu_type = 'F'")).isZero();

            // 4. 角色 1（admin）/ 100（SuperUser）兜底：营销管理 + CRM 目录 + 页面 + 按钮
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + marketingRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + crmRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + feedbackPage)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + feedbackHandleBtn)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingRoot + "," + crmRoot + ","
                        + feedbackPage + "," + feedbackHandleBtn + ")")).isEqualTo(4);
            }

            // 5. 既有 mkt:crm:query 角色（role 10）：获页面与 CRM/营销管理上级目录，不获处理按钮
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + feedbackPage)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + crmRoot)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + marketingRoot)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + feedbackHandleBtn)).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + appointmentPage)).isEqualTo(1);

            // 6. 既有 mkt:crm:manage 角色（role 11）：获按钮、页面（按钮挂在可见页面下）与上级目录
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + feedbackHandleBtn)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + feedbackPage)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + crmRoot)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + marketingRoot)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + crmManageBtn)).isEqualTo(1);

            // 7. 无关角色（role 2）零授权；既有角色（role 12）既有授权保留且零新增
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12"
                    + " AND menu_id = " + legacyMenuId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12"
                    + " AND menu_id IN (" + marketingRoot + "," + crmRoot + ","
                    + feedbackPage + "," + feedbackHandleBtn + ")")).isZero();
            // 角色 1 既有授权行保留
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id = " + legacyMenuId)).isEqualTo(1);

            // 8. 纯 DML 无 DDL
            String migrationSql = readMigrationSql();
            String dmlOnly = stripComments(migrationSql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "UPDATE ");

            // 9. 幂等：直接重放 V41 SQL 两次，菜单/权限码/授权记录数均不增长
            int menuCountAfterV41 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV41 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV41);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV41);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + crmRoot
                    + " AND path = 'feedback'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + feedbackPage
                    + " AND perms = 'mkt:crm:feedback:handle'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:crm:feedback:%'")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:crm:feedback:%'"
                    + " OR menu_id IN (" + marketingRoot + "," + crmRoot + ")")).isEqualTo(4);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingRoot + "," + crmRoot + ","
                        + feedbackPage + "," + feedbackHandleBtn + ")")).isEqualTo(4);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + feedbackHandleBtn)).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (" + feedbackPage + "," + crmRoot + "," + marketingRoot + ")"))
                    .isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id IN (" + marketingRoot + "," + crmRoot + ","
                    + feedbackPage + "," + feedbackHandleBtn + ")")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12")).isEqualTo(1);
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
     * 预置基础根目录（模拟 V1 之上的既有平台数据），使后续迁移可正常锚定。
     */
    private void seedBaseRoot() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, "
                    + "query, route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, "
                    + "create_by, create_time) VALUES (2000, '数字底座', 0, 40, 'edd', NULL, NULL, '', 1, 0, "
                    + "'M', '0', '0', '', 'iov', 'admin', NOW())");
        }
    }

    /**
     * 预置角色与既有授权：
     * role 1 超级管理员（既有 edd 授权）、role 100 超级用户、role 2 无关角色（无授权）、
     * role 10 既有 mkt:crm:query 角色（仅授权预约试驾页面，无 CRM/营销管理目录）、
     * role 11 既有 mkt:crm:manage 角色（仅授权旧 CRM 按钮，无页面与目录）、
     * role 12 既有角色（仅授权 edd 目录，无任何 CRM 权限）。
     */
    private void seedRolesAndLegacyGrants(long legacyMenuId, long appointmentPage, long crmManageBtn)
            throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (1, '超级管理员', 'admin', 1, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (100, '超级用户', 'SuperUser', 2, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (2, '普通角色', 'common', 3, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (10, 'CRM查询角色', 'crm_query', 4, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (11, 'CRM管理角色', 'crm_manage', 5, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                    + "create_by, create_time) VALUES (12, '既有角色', 'legacy', 6, '0', 'admin', NOW())");
            statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, " + legacyMenuId + ")");
            statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + appointmentPage + ")");
            statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (11, " + crmManageBtn + ")");
            statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (12, " + legacyMenuId + ")");
        }
    }

    private String readMigrationSql() throws Exception {
        try (InputStream inputStream = getClass().getResourceAsStream(MIGRATION_SQL)) {
            assertThat(inputStream).as("classpath 迁移脚本应存在: " + MIGRATION_SQL).isNotNull();
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private String stripComments(String sql) {
        StringBuilder builder = new StringBuilder();
        for (String line : sql.split("\\R")) {
            if (line.trim().startsWith("--")) {
                continue;
            }
            builder.append(line).append('\n');
        }
        return builder.toString();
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
