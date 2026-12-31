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
 * 国地标菜单组件路径修复与旧重复节点停用迁移集成测试（V47，
 * EDD-MPT-REQ/DSN-CR-014 生产修复）。
 * <p>
 * 复现生产快照：V46 复用旧节点 2173/2174（component 为小写 serverplatform/clientplatform），
 * 其余四类旧节点保留并与 V46 新建四页面并存；执行 V47 后断言：
 * 六页面 component/path/perms/order/visible/status 统一为共享契约（camelCase），
 * 服务端平台/客户端平台排在前两位且组件可被 MPT-UI 解析；旧四节点停用（visible/status=1）
 * 但保留原 ID/字段/权限/授权；admin/SuperUser 兜底授权、common 不扩权；纯 DML 且幂等。
 */
class RsmsMenuMigrationV47IT {

    private static final String MYSQL_HOST = env("MPT_RSMS_IT_MYSQL_HOST", "127.0.0.1");
    private static final String MYSQL_PORT = env("MPT_RSMS_IT_MYSQL_PORT", "3306");
    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";
    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";
    private static final String USER = "root";
    private static final String PASSWORD = "9jpHx:G9NBM@Wst";
    private static final String DATABASE = "db_mpt_rsms_menu_v47_it";
    private static final String URL = HOST + DATABASE + PARAMS;
    private static final String V47_SQL = "/db/migration/V47__rsms_menu_fix_component_paths.sql";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过国地标 V47 迁移集成测试");
    }

    @Test
    @DisplayName("V47 生产快照：修正六页面组件路径、停用旧重复节点、保留字段与授权且幂等")
    void fixProductionSnapshot() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 10, 11, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "National & Local Standards", iovId, 20, "rsms",
                    null, null, "LegacyRsmsRoute", "M", "", "legacy-rsms-icon");
            // 生产旧节点：serverPlatform/clientPlatform 被 V46 复用，component 为旧小写路径
            long spId = insertMenu("服务端平台", "Custom Server Platform", rsmsId, 10, "serverPlatform",
                    "iov/rsms/serverplatform/index", null, "LegacyServerPlatformRoute", "C",
                    "iov:rsms:serverPlatform:list", "legacy-server-icon");
            long cpId = insertMenu("客户端平台", "", rsmsId, 20, "clientPlatform",
                    "iov/rsms/clientplatform/index", null, "LegacyClientPlatformRoute", "C",
                    "iov:rsms:clientPlatform:list", "legacy-client-icon");
            long legacyVehicleId = insertMenu("上报车辆", "Legacy Reported Vehicles", rsmsId, 30,
                    "reportVehicle", "iov/rsms/reportvehicle/index", null, "", "C",
                    "iov:rsms:reportVehicle:list", "legacy-vehicle-icon");
            long legacyMessageId = insertMenu("国标消息历史", "Legacy Message History", rsmsId, 40,
                    "vehicleGbMessage", "iov/rsms/vehiclegbmessage/index", null, "", "C",
                    "iov:rsms:vehicleGbMessage:list", "legacy-message-icon");
            long legacyAlarmId = insertMenu("国标报警历史", "Legacy Alarm History", rsmsId, 50,
                    "vehicleGbAlarm", "iov/rsms/vehiclegbalarm/index", null, "", "C",
                    "iov:rsms:vehicleGbAlarm:list", "legacy-alarm-icon");
            long legacyReportId = insertMenu("国标检测报告", "Legacy Test Reports", rsmsId, 60,
                    "gbInspectionReport", "iov/rsms/gbinspectionreport/index", null, "", "C",
                    "iov:rsms:gbInspectionReport:list", "legacy-report-icon");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (11, "
                        + legacyVehicleId + ")");
            }

            // V46 生产执行结果：复用旧 sp/cp 节点，新建 vehicle/message/alarm/report 四页面与按钮
            migrateTo("46");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND component = 'iov/rsms/serverplatform/index' AND order_num = 10")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + cpId
                    + " AND component = 'iov/rsms/clientplatform/index' AND order_num = 20")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN ("
                    + legacyVehicleId + "," + legacyMessageId + "," + legacyAlarmId + "," + legacyReportId
                    + ") AND visible = '0' AND status = '0'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1")).isEqualTo(33);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100")).isEqualTo(33);

            // 执行 V47
            migrateTo("47");

            // 1. 六页面：camelCase component、正确 path/perms/order/visible/status
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                    + " AND path = 'serverPlatform' AND component = 'iov/rsms/serverPlatform/index'"
                    + " AND perms = 'iov:rsms:serverPlatform:list' AND order_num = 1"
                    + " AND visible = '0' AND status = '0'"
                    + " AND menu_name_en = 'Custom Server Platform'"
                    + " AND icon = 'legacy-server-icon' AND route_name = 'LegacyServerPlatformRoute'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + cpId
                    + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                    + " AND path = 'clientPlatform' AND component = 'iov/rsms/clientPlatform/index'"
                    + " AND perms = 'iov:rsms:clientPlatform:list' AND order_num = 2"
                    + " AND visible = '0' AND status = '0'"
                    + " AND menu_name_en = 'Client Platform'"
                    + " AND icon = 'legacy-client-icon' AND route_name = 'LegacyClientPlatformRoute'"))
                    .isEqualTo(1);

            String[][] pages = {
                    {"vehicle", "iov/rsms/vehicle/index", "iov:rsms:vehicle:list", "3"},
                    {"message", "iov/rsms/message/index", "iov:rsms:message:list", "4"},
                    {"alarm", "iov/rsms/alarm/index", "iov:rsms:alarm:list", "5"},
                    {"report", "iov/rsms/report/index", "iov:rsms:report:list", "6"}
            };
            for (String[] page : pages) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                        + " AND menu_type = 'C' AND path = '" + page[0] + "'"
                        + " AND component = '" + page[1] + "' AND perms = '" + page[2] + "'"
                        + " AND order_num = " + page[3] + " AND visible = '0' AND status = '0'"))
                        .isEqualTo(1);
            }
            // 六个共享契约页面每个 path 仅一个 C 节点
            for (String path : new String[]{"serverPlatform", "clientPlatform", "vehicle", "message",
                    "alarm", "report"}) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                        + " AND menu_type = 'C' AND path = '" + path + "'")).isEqualTo(1);
            }
            // 按钮仍挂在对应页面上（服务端/客户端按钮在复用旧节点下）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + spId
                    + " AND menu_type = 'F' AND perms LIKE 'iov:rsms:serverPlatform:%'")).isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + cpId
                    + " AND menu_type = 'F' AND perms LIKE 'iov:rsms:clientPlatform:%'")).isEqualTo(5);

            // 2. 旧四节点停用但保留原 ID/字段/权限/授权
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN ("
                    + legacyVehicleId + "," + legacyMessageId + "," + legacyAlarmId + "," + legacyReportId
                    + ") AND visible = '1' AND status = '1'")).isEqualTo(4);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyVehicleId
                    + " AND path = 'reportVehicle' AND component = 'iov/rsms/reportvehicle/index'"
                    + " AND perms = 'iov:rsms:reportVehicle:list' AND order_num = 30"
                    + " AND menu_name_en = 'Legacy Reported Vehicles' AND icon = 'legacy-vehicle-icon'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyMessageId
                    + " AND path = 'vehicleGbMessage' AND perms = 'iov:rsms:vehicleGbMessage:list'"
                    + " AND order_num = 40")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyAlarmId
                    + " AND path = 'vehicleGbAlarm' AND perms = 'iov:rsms:vehicleGbAlarm:list'"
                    + " AND order_num = 50")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyReportId
                    + " AND path = 'gbInspectionReport' AND perms = 'iov:rsms:gbInspectionReport:list'"
                    + " AND order_num = 60")).isEqualTo(1);
            // role 11 既有旧授权保留、不被扩权
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + legacyVehicleId)).isEqualTo(1);

            // 3. 授权：admin/SuperUser 六页面+25 按钮+上级链路（31 权限点），common 不扩权
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + rsmsId + " OR m.perms LIKE 'iov:rsms:%')"))
                        .isEqualTo(32);
                for (long pageId : new long[]{spId, cpId}) {
                    assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                            + " AND menu_id = " + pageId)).isEqualTo(1);
                }
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'iov:rsms:%')"))
                    .isZero();

            // 4. 幂等：重放 V47 SQL 两次无任何变化
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String sql = readSql();
            executeSqlScript(sql);
            executeSqlScript(sql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND component = 'iov/rsms/serverPlatform/index' AND order_num = 1"
                    + " AND visible = '0' AND status = '0'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyVehicleId
                    + " AND visible = '1' AND status = '1' AND path = 'reportVehicle'")).isEqualTo(1);

            // 5. 纯 DML、无硬编码 menu_id、不改历史脚本
            String dmlOnly = stripComments(sql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE", "UPDATE SYS_ROLE");
            assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s*=\\s*\\d+");
            assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s+IN\\s*\\(\\s*\\d+");
            assertThat(sql).doesNotContain("2226");
            assertThat(sql).contains("iov/rsms/serverPlatform/index", "iov/rsms/clientPlatform/index");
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

    private void seedRoles(long... roleIds) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status, "
                             + "create_by, create_time) VALUES (?, ?, ?, ?, '0', 'admin', NOW())")) {
            for (long roleId : roleIds) {
                statement.setLong(1, roleId);
                statement.setString(2, "角色" + roleId);
                statement.setString(3, "role_" + roleId);
                statement.setInt(4, (int) roleId);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private long insertMenu(String menuName, String menuNameEn, long parentId, int orderNum,
                            String path, String component, String query, String routeName,
                            String menuType, String perms, String icon) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path, "
                             + "component, query, route_name, is_frame, is_cache, menu_type, visible, status, "
                             + "perms, icon, create_by, create_time) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?, '0', '0', ?, ?, 'admin', NOW())",
                     Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, menuName);
            statement.setString(2, menuNameEn);
            statement.setLong(3, parentId);
            statement.setInt(4, orderNum);
            statement.setString(5, path);
            statement.setString(6, component);
            statement.setString(7, query);
            statement.setString(8, routeName);
            statement.setString(9, menuType);
            statement.setString(10, perms);
            statement.setString(11, icon);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                assertThat(keys.next()).isTrue();
                return keys.getLong(1);
            }
        }
    }

    private String readSql() throws Exception {
        try (InputStream inputStream = getClass().getResourceAsStream(V47_SQL)) {
            assertThat(inputStream).as("classpath 迁移脚本应存在: " + V47_SQL).isNotNull();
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
