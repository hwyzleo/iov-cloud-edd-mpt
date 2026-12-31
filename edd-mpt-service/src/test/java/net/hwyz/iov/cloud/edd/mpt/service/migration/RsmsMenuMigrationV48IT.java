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
 * 国地标监管菜单新语义配套修正迁移集成测试（V48，
 * EDD-MPT-REQ/DSN-CR-014 修订 / VFR-12-004 v2）。
 * <p>
 * 场景 1（生产 V47 后快照）：复现旧节点 2173/2174 复用后修正为 camelCase 组件、
 * 2472~2475 新建四页面、2175~2178 旧重复节点已停用且 role 1/100 已获授权；
 * 执行 V48 后断言六 canonical 页面 component/path/perms/order/visible/status 正确、
 * 31 个权限点与 25 按钮挂载正确、旧节点保留停用与原字段/授权、admin/SuperUser
 * 兜底 33 节点、common 不扩权、既有非空名称保留、重放 V48 两次幂等、纯 DML 且
 * 无硬编码 menu_id。
 * <p>
 * 场景 2（V48 自愈能力）：在 V47 基线上制造 canonical 页面缺失/按钮父级悬空、
 * 旧 perms 重复页面（含 canonical path + 旧 perms）、空菜单名称/英文名；
 * 执行 V48 后断言 canonical 页面补建并接管 canonical 按钮、旧 perms 重复页面停用
 * 保留、非空名称保留且空值回填、admin 兜底 33 节点、common 零扩权、重放幂等。
 *
 * @author hwyz_leo
 */
class RsmsMenuMigrationV48IT {

    private static final String MYSQL_HOST = env("MPT_RSMS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_RSMS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_rsms_menu_v48_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String V48_SQL = "/db/migration/V48__rsms_menu_v2_semantics.sql";

    private static final String PAGE_PERMS = "'iov:rsms:serverPlatform:list',"
            + "'iov:rsms:clientPlatform:list','iov:rsms:vehicle:list',"
            + "'iov:rsms:message:list','iov:rsms:alarm:list','iov:rsms:report:list'";

    private static final String BUTTON_PERMS = buildButtonPermsSql();

    private static final String ALL_CANONICAL_PERMS = PAGE_PERMS + "," + BUTTON_PERMS;

    private static final String[][] PAGES = {
            {"serverPlatform", "iov/rsms/serverPlatform/index", "iov:rsms:serverPlatform:list", "1"},
            {"clientPlatform", "iov/rsms/clientPlatform/index", "iov:rsms:clientPlatform:list", "2"},
            {"vehicle", "iov/rsms/vehicle/index", "iov:rsms:vehicle:list", "3"},
            {"message", "iov/rsms/message/index", "iov:rsms:message:list", "4"},
            {"alarm", "iov/rsms/alarm/index", "iov:rsms:alarm:list", "5"},
            {"report", "iov/rsms/report/index", "iov:rsms:report:list", "6"}
    };

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过国地标 V48 迁移集成测试");
    }

    @Test
    @DisplayName("V48 生产 V47 后快照：六页面/31 权限/25 按钮/兜底授权正确、旧节点停用保留且幂等")
    void verifyProductionV47SnapshotAfterV48() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 10, 11, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "Custom National & Local Standards", iovId, 20, "rsms",
                    null, null, "LegacyRsmsRoute", "M", "", "legacy-rsms-icon");
            // 生产旧节点：服务端平台/客户端平台被 V46 复用，component 为旧小写路径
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
                // common(2) 已有车联管理授权但不应被扩权到国地标/页面/按钮
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
                // role 10 仅有服务端平台页面授权，V46 补齐上级链路后 V48 不应再增加
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + spId + ")");
                // role 11 仅有历史旧路径授权，应保留且不被扩链/扩权
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (11, "
                        + legacyVehicleId + ")");
            }

            // 先执行到 V47，形成生产 V47 后快照
            migrateTo("46");
            migrateTo("47");

            long vehicleId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'vehicle'");
            long messageId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'message'");
            long alarmId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'alarm'");
            long reportId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'report'");
            long[] pageIds = {spId, cpId, vehicleId, messageId, alarmId, reportId};

            // 断言 V47 后快照符合预期：六页面 canonical、旧四节点停用
            assertCanonicalPages(rsmsId, pageIds);
            assertLegacyNodes(legacyVehicleId, legacyMessageId, legacyAlarmId, legacyReportId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id IN ("
                    + join(pageIds) + ") AND menu_type = 'F' AND perms IN (" + BUTTON_PERMS + ")"))
                    .isEqualTo(25);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + join(iovId, rsmsId, pageIds) + ")")).isEqualTo(8);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId + " AND m.menu_type = 'F'"
                        + " AND m.perms IN (" + BUTTON_PERMS + ")")).isEqualTo(25);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);

            // 执行 V48
            migrateTo("48");

            // 1. 六个 canonical 页面：component/path/perms/order/visible/status 正确
            assertCanonicalPages(rsmsId, pageIds);
            for (String[] page : PAGES) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                        + " AND menu_type = 'C' AND path = '" + page[0] + "'"
                        + " AND component = '" + page[1] + "' AND perms = '" + page[2] + "'"
                        + " AND order_num = " + page[3] + " AND visible = '0' AND status = '0'"))
                        .isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                        + " AND menu_type = 'C' AND perms = '" + page[2] + "'")).isEqualTo(1);
            }
            // 名称/英文名：既有非空值保持，空值回填为 canonical 默认值
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND menu_name = '服务端平台' AND menu_name_en = 'Custom Server Platform'"
                    + " AND icon = 'legacy-server-icon' AND route_name = 'LegacyServerPlatformRoute'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + cpId
                    + " AND menu_name = '客户端平台' AND menu_name_en = 'Client Platform'"
                    + " AND icon = 'legacy-client-icon' AND route_name = 'LegacyClientPlatformRoute'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + rsmsId
                    + " AND menu_name = '国地标' AND menu_name_en = 'Custom National & Local Standards'"))
                    .isEqualTo(1);

            // 2. 31 个权限点与 25 个 canonical 按钮挂载正确
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_CANONICAL_PERMS + ")"))
                    .isEqualTo(31);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms IN ("
                    + ALL_CANONICAL_PERMS + ")")).isEqualTo(31);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + PAGE_PERMS + ")"))
                    .isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + BUTTON_PERMS + ")"))
                    .isEqualTo(25);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id IN ("
                    + join(pageIds) + ") AND menu_type = 'F' AND perms IN (" + BUTTON_PERMS + ")"))
                    .isEqualTo(25);
            int[] expectedButtonCounts = {5, 5, 4, 3, 3, 5};
            for (int i = 0; i < pageIds.length; i++) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + pageIds[i]
                        + " AND menu_type = 'F' AND perms IN (" + BUTTON_PERMS + ")"))
                        .isEqualTo(expectedButtonCounts[i]);
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + pageIds[i]
                        + " AND menu_type = 'F' AND visible = '0' AND status = '0'"))
                        .isEqualTo(expectedButtonCounts[i]);
            }

            // 3. 旧历史重复节点保持停用且保留原 ID/字段/perms/授权
            assertLegacyNodes(legacyVehicleId, legacyMessageId, legacyAlarmId, legacyReportId);
            for (long legacyId : new long[]{legacyVehicleId, legacyMessageId, legacyAlarmId, legacyReportId}) {
                assertThat(legacyId).isNotIn(java.util.Arrays.stream(pageIds).boxed().toList());
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + legacyVehicleId)).isEqualTo(1);

            // 4. 授权：admin/SuperUser 兜底 33 节点（车联管理+国地标+6 页面+25 按钮）
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + iovId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + rsmsId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + join(pageIds) + ")")).isEqualTo(6);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId + " AND m.menu_type = 'F'"
                        + " AND m.perms IN (" + BUTTON_PERMS + ")"
                        + " AND m.parent_id IN (" + join(pageIds) + ")")).isEqualTo(25);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + join(legacyVehicleId, legacyMessageId,
                        legacyAlarmId, legacyReportId) + ")")).isZero();
            }
            // common(2) 不扩权；role 10 保持 V46 补齐的 3 条；role 11 保持 1 条
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + iovId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (" + join(rsmsId, pageIds) + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu"
                    + " WHERE perms LIKE 'iov:rsms:%')")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);

            // 5. 幂等：重放 V48 SQL 两次无任何变化
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String sql = readSql();
            executeSqlScript(sql);
            executeSqlScript(sql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertCanonicalPages(rsmsId, pageIds);
            assertLegacyNodes(legacyVehicleId, legacyMessageId, legacyAlarmId, legacyReportId);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
            }

            // 6. 纯 DML、无硬编码 menu_id、不改历史脚本
            String dmlOnly = stripComments(sql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE", "UPDATE SYS_ROLE");
            assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s*=\\s*\\d+");
            assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s+IN\\s*\\(\\s*\\d+");
            assertThat(sql).doesNotContain("2173", "2174", "2175", "2176", "2177", "2178",
                    "2472", "2473", "2474", "2475", "2226");
            for (String[] page : PAGES) {
                assertThat(sql).contains(page[1]);
            }
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V48 自愈：缺失 canonical 页面补建、旧 perms 重复页面停用、空名称回填且不覆盖非空")
    void repairMissingCanonicalAndDisableOldPermsDuplicates() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 20, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "National & Local Standards", iovId, 20, "rsms",
                    null, null, "", "M", "", "globe");
            migrateTo("47");

            long spId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'serverPlatform'");
            long cpId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'clientPlatform'");
            long messageId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'message'");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                // common(2) 已有车联管理/服务端平台授权，V48 只能保持不能扩权
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + spId + ")");
                // 非空名称保留 / 空名称或英文名待回填
                statement.execute("UPDATE sys_menu SET menu_name = '自定义服务端平台', menu_name_en = ''"
                        + " WHERE menu_id = " + spId);
                statement.execute("UPDATE sys_menu SET menu_name = '', menu_name_en = '自定义客户端平台'"
                        + " WHERE menu_id = " + cpId);
                // 制造 canonical 页面缺失：删除 message 页面与其页面授权，遗留 3 个 canonical 按钮父级悬空
                statement.execute("DELETE FROM sys_role_menu WHERE menu_id = " + messageId);
                statement.execute("DELETE FROM sys_menu WHERE menu_id = " + messageId);
                // 旧 perms 重复页面（旧 path + 旧 perms），故意设为启用态
                statement.execute("INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path,"
                        + " component, query, route_name, is_frame, is_cache, menu_type, visible, status,"
                        + " perms, icon, create_by, create_time) VALUES"
                        + " ('旧上报车辆', 'Old Reported Vehicles', " + rsmsId + ", 30, 'reportVehicle',"
                        + " 'iov/rsms/reportVehicle/index', NULL, '', 1, 0, 'C', '0', '0',"
                        + " 'iov:rsms:reportVehicle:list', 'legacy-car', 'admin', NOW())");
                // canonical path 但旧 perms 的重复页面，同样应被停用保留
                statement.execute("INSERT INTO sys_menu (menu_name, menu_name_en, parent_id, order_num, path,"
                        + " component, query, route_name, is_frame, is_cache, menu_type, visible, status,"
                        + " perms, icon, create_by, create_time) VALUES"
                        + " ('旧车辆模板', 'Old Vehicle Template', " + rsmsId + ", 31, 'vehicle',"
                        + " 'iov/rsms/vehicle/index', NULL, '', 1, 0, 'C', '0', '0',"
                        + " 'iov:rsms:oldVehicle:list', 'legacy-car', 'admin', NOW())");
            }
            long oldVehiclePathId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND perms = 'iov:rsms:reportVehicle:list'");
            long oldVehiclePermsId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND perms = 'iov:rsms:oldVehicle:list'");

            migrateTo("48");

            long newMessageId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'message' AND perms = 'iov:rsms:message:list'");
            assertThat(newMessageId).isNotEqualTo(messageId);
            long vehicleId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'vehicle' AND perms = 'iov:rsms:vehicle:list'");
            long alarmId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'alarm' AND perms = 'iov:rsms:alarm:list'");
            long reportId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'report' AND perms = 'iov:rsms:report:list'");
            long[] pageIds = {spId, cpId, vehicleId, newMessageId, alarmId, reportId};

            assertCanonicalPages(rsmsId, pageIds);
            for (String[] page : PAGES) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                        + " AND menu_type = 'C' AND path = '" + page[0] + "'"
                        + " AND component = '" + page[1] + "' AND perms = '" + page[2] + "'"
                        + " AND order_num = " + page[3] + " AND visible = '0' AND status = '0'"))
                        .isEqualTo(1);
            }
            // 名称：非空保留，空值按 canonical 回填
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND menu_name = '自定义服务端平台' AND menu_name_en = 'Server Platform'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + cpId
                    + " AND menu_name = '客户端平台' AND menu_name_en = '自定义客户端平台'"))
                    .isEqualTo(1);

            // canonical 按钮仍为 25 个且全部挂回 canonical 页面（含补建的 message 页面）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_CANONICAL_PERMS + ")"))
                    .isEqualTo(31);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + BUTTON_PERMS + ")"))
                    .isEqualTo(25);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + newMessageId
                    + " AND menu_type = 'F' AND perms IN ('iov:rsms:message:query',"
                    + "'iov:rsms:message:resend','iov:rsms:message:export')")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id IN ("
                    + join(pageIds) + ") AND menu_type = 'F' AND perms IN (" + BUTTON_PERMS + ")"))
                    .isEqualTo(25);

            // 旧 perms 重复页面停用并保留原字段/授权引用
            for (long dupId : new long[]{oldVehiclePathId, oldVehiclePermsId}) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + dupId
                        + " AND visible = '1' AND status = '1'"
                        + " AND icon = 'legacy-car' AND menu_name_en LIKE 'Old %'")).isEqualTo(1);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + oldVehiclePathId
                    + " AND path = 'reportVehicle' AND component = 'iov/rsms/reportVehicle/index'"
                    + " AND perms = 'iov:rsms:reportVehicle:list'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + oldVehiclePermsId
                    + " AND path = 'vehicle' AND component = 'iov/rsms/vehicle/index'"
                    + " AND perms = 'iov:rsms:oldVehicle:list'")).isEqualTo(1);

            // admin/SuperUser 兜底 33 节点；common 保持原 2 条不扩权；无关 role 20 无授权
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + join(iovId, rsmsId, pageIds) + ")")).isEqualTo(8);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId + " AND m.menu_type = 'F'"
                        + " AND m.perms IN (" + BUTTON_PERMS + ")")).isEqualTo(25);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (" + join(iovId, spId) + ")")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 20")).isZero();

            // 幂等重放两次
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String sql = readSql();
            executeSqlScript(sql);
            executeSqlScript(sql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertCanonicalPages(rsmsId, pageIds);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN ("
                    + oldVehiclePathId + "," + oldVehiclePermsId + ")"
                    + " AND visible = '1' AND status = '1'")).isEqualTo(2);
        } finally {
            dropDatabase();
        }
    }

    private void assertCanonicalPages(long rsmsId, long[] pageIds) throws Exception {
        for (int i = 0; i < PAGES.length; i++) {
            String[] page = PAGES[i];
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageIds[i]
                    + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                    + " AND path = '" + page[0] + "' AND component = '" + page[1] + "'"
                    + " AND perms = '" + page[2] + "' AND order_num = " + page[3]
                    + " AND visible = '0' AND status = '0'")).isEqualTo(1);
        }
    }

    private void assertLegacyNodes(long... legacyIds) throws Exception {
        String[][] expected = {
                {"reportVehicle", "iov/rsms/reportvehicle/index", "iov:rsms:reportVehicle:list",
                        "30", "Legacy Reported Vehicles", "legacy-vehicle-icon"},
                {"vehicleGbMessage", "iov/rsms/vehiclegbmessage/index", "iov:rsms:vehicleGbMessage:list",
                        "40", "Legacy Message History", "legacy-message-icon"},
                {"vehicleGbAlarm", "iov/rsms/vehiclegbalarm/index", "iov:rsms:vehicleGbAlarm:list",
                        "50", "Legacy Alarm History", "legacy-alarm-icon"},
                {"gbInspectionReport", "iov/rsms/gbinspectionreport/index",
                        "iov:rsms:gbInspectionReport:list", "60", "Legacy Test Reports",
                        "legacy-report-icon"}
        };
        for (int i = 0; i < legacyIds.length; i++) {
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyIds[i]
                    + " AND visible = '1' AND status = '1'"
                    + " AND path = '" + expected[i][0] + "'"
                    + " AND component = '" + expected[i][1] + "'"
                    + " AND perms = '" + expected[i][2] + "'"
                    + " AND order_num = " + expected[i][3]
                    + " AND menu_name_en = '" + expected[i][4] + "'"
                    + " AND icon = '" + expected[i][5] + "'")).isEqualTo(1);
        }
    }

    private static String buildButtonPermsSql() {
        StringBuilder builder = new StringBuilder();
        String[][] specs = {
                {"serverPlatform", "query", "add", "edit", "delete", "test"},
                {"clientPlatform", "query", "add", "edit", "delete", "test"},
                {"vehicle", "query", "add", "edit", "export"},
                {"message", "query", "resend", "export"},
                {"alarm", "query", "handle", "export"},
                {"report", "query", "add", "edit", "delete", "export"}
        };
        for (String[] spec : specs) {
            for (int i = 1; i < spec.length; i++) {
                if (builder.length() > 0) {
                    builder.append(',');
                }
                builder.append('\'').append("iov:rsms:").append(spec[0]).append(':').append(spec[i])
                        .append('\'');
            }
        }
        return builder.toString();
    }

    private static String join(long... ids) {
        StringBuilder builder = new StringBuilder();
        for (long id : ids) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(id);
        }
        return builder.toString();
    }

    private static String join(long first, long[] ids) {
        return first + "," + join(ids);
    }

    private static String join(long first, long second, long[] ids) {
        return first + "," + second + "," + join(ids);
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
        try (InputStream inputStream = getClass().getResourceAsStream(V48_SQL)) {
            assertThat(inputStream).as("classpath 迁移脚本应存在: " + V48_SQL).isNotNull();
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
