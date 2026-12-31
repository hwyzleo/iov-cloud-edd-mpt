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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 车联管理 → 国地标监管管理入口菜单权限迁移集成测试（V46，
 * EDD-MPT-REQ/DSN-CR-014，VFR-12-004）。
 * <p>
 * 场景 A（空基线）：Flyway 迁移至 V45（V46 前置链）并预置车联管理目录与角色 1/2/100，
 * 断言无 iov:rsms:* 节点；执行 V46 后新增 1 目录 + 6 页面 + 25 按钮（共 32 节点），
 * 31 条权限码精确落地、字段/父级/顺序/中英文名/组件正确，角色 1/100 各获 33 节点授权
 * （含车联管理一级目录链路），common(2) 零新增；脚本纯 DML 无 DDL 且无硬编码 menu_id；
 * 连续重放 V46 两次幂等。
 * <p>
 * 场景 B（生产快照同构）：预置生产既有 国地标(2172 同构) 目录与六类旧页面（其中服务端平台/
 * 客户端平台与共享契约 path/perms 一致但字段异形、英文名缺失或既有；其余四类为历史
 * path/perms），以及既有角色授权；执行 V46 后验证：既有节点保留原 ID/字段，仅空值回填
 * 英文名；缺失的共享契约页面/按钮补齐；历史旧路径节点不被改写也不被越权扩链；既有目标
 * 页面角色补齐页面/国地标/车联管理链路；admin/SuperUser 兜底 33 节点，common 不扩权，
 * 既有授权不回收；重复执行幂等。
 * <p>
 * 场景 C（父级缺失安全跳过）：车联管理目录不存在时执行 V46，不创建任何节点、不产生任何
 * 授权；重放幂等。
 *
 * @author hwyz_leo
 */
class RsmsMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_RSMS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_RSMS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_rsms_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V46__rsms_menu_permissions.sql";

    private static final Map<String, PageSpec> PAGES = new LinkedHashMap<>();

    static {
        PAGES.put("serverPlatform", new PageSpec("serverPlatform", "服务端平台", "Server Platform",
                "iov/rsms/serverPlatform/index", "iov:rsms:serverPlatform:list", "server", 1,
                new String[][]{
                        {"query", "服务端平台查询", "Server Platform Query", "1"},
                        {"add", "服务端平台新增", "Server Platform Add", "2"},
                        {"edit", "服务端平台修改", "Server Platform Edit", "3"},
                        {"delete", "服务端平台删除", "Server Platform Delete", "4"},
                        {"test", "服务端平台测试", "Server Platform Test", "5"}
                }));
        PAGES.put("clientPlatform", new PageSpec("clientPlatform", "客户端平台", "Client Platform",
                "iov/rsms/clientPlatform/index", "iov:rsms:clientPlatform:list", "monitor", 2,
                new String[][]{
                        {"query", "客户端平台查询", "Client Platform Query", "1"},
                        {"add", "客户端平台新增", "Client Platform Add", "2"},
                        {"edit", "客户端平台修改", "Client Platform Edit", "3"},
                        {"delete", "客户端平台删除", "Client Platform Delete", "4"},
                        {"test", "客户端平台测试", "Client Platform Test", "5"}
                }));
        PAGES.put("vehicle", new PageSpec("vehicle", "上报车辆", "Reported Vehicles",
                "iov/rsms/vehicle/index", "iov:rsms:vehicle:list", "car-front", 3,
                new String[][]{
                        {"query", "上报车辆查询", "Reported Vehicle Query", "1"},
                        {"add", "上报车辆新增", "Reported Vehicle Add", "2"},
                        {"edit", "上报车辆修改", "Reported Vehicle Edit", "3"},
                        {"export", "上报车辆导出", "Reported Vehicle Export", "4"}
                }));
        PAGES.put("message", new PageSpec("message", "国标消息历史", "National Standard Message History",
                "iov/rsms/message/index", "iov:rsms:message:list", "history", 4,
                new String[][]{
                        {"query", "国标消息查询", "National Standard Message Query", "1"},
                        {"resend", "国标消息补报", "National Standard Message Resend", "2"},
                        {"export", "国标消息导出", "National Standard Message Export", "3"}
                }));
        PAGES.put("alarm", new PageSpec("alarm", "国标报警历史", "National Standard Alarm History",
                "iov/rsms/alarm/index", "iov:rsms:alarm:list", "triangle-alert", 5,
                new String[][]{
                        {"query", "国标报警查询", "National Standard Alarm Query", "1"},
                        {"handle", "国标报警处理", "National Standard Alarm Handle", "2"},
                        {"export", "国标报警导出", "National Standard Alarm Export", "3"}
                }));
        PAGES.put("report", new PageSpec("report", "国标检测报告", "National Standard Test Reports",
                "iov/rsms/report/index", "iov:rsms:report:list", "file-check", 6,
                new String[][]{
                        {"query", "国标检测报告查询", "National Standard Report Query", "1"},
                        {"add", "国标检测报告新增", "National Standard Report Add", "2"},
                        {"edit", "国标检测报告修改", "National Standard Report Edit", "3"},
                        {"delete", "国标检测报告删除", "National Standard Report Delete", "4"},
                        {"export", "国标检测报告导出", "National Standard Report Export", "5"}
                }));
    }

    private static final String ALL_PERMS = buildAllPermsSql();

    private static final String PAGE_PERMS = "'iov:rsms:serverPlatform:list','iov:rsms:clientPlatform:list',"
            + "'iov:rsms:vehicle:list','iov:rsms:message:list',"
            + "'iov:rsms:alarm:list','iov:rsms:report:list'";

    private static final String BUTTON_PERMS = buildButtonPermsSql();

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过国地标菜单迁移集成测试");
    }

    @Test
    @DisplayName("V46 空基线：新增国地标目录 + 6 页面 + 25 按钮与 31 条权限码，授权 1/100 且幂等")
    void migrateFromEmptyBaseline() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'rsms'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'iov:rsms:%'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isZero();
            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");

            migrateTo("46");

            // 1. 目录：国地标（M，父级=车联管理，path=rsms）
            long rsmsRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + iovId + " AND path = 'rsms' AND menu_type = 'M'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + rsmsRoot
                    + " AND menu_name = '国地标' AND menu_name_en = 'National & Local Standards'"
                    + " AND parent_id = " + iovId + " AND order_num = 1 AND path = 'rsms'"
                    + " AND component IS NULL AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'M' AND visible = '0' AND status = '0'"
                    + " AND perms = '' AND icon = 'globe' AND create_by = 'admin'")).isEqualTo(1);

            // 2. 六类页面（C）与 25 按钮（F）
            long[] pageIds = assertRsmsMenuCreated(rsmsRoot);

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 32);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'iov:rsms:%'")).isEqualTo(31);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms LIKE 'iov:rsms:%'"))
                    .isEqualTo(31);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS + ")")).isEqualTo(31);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms IN (" + PAGE_PERMS + ")")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + BUTTON_PERMS + ")")).isEqualTo(25);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + PAGE_PERMS + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms IN (" + BUTTON_PERMS + ")")).isZero();

            // 3. 角色 1/100 各获 32 节点 + 车联管理 = 33 授权；common(2) 零新增
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN (" + joinIds(rsmsRoot, pageIds)
                    + ") OR perms LIKE 'iov:rsms:%'")).isEqualTo(32);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + iovId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + rsmsRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + rsmsRoot + " OR m.perms LIKE 'iov:rsms:%')")).isEqualTo(32);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(66);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            // 4. 纯 DML 无 DDL、无硬编码 menu_id
            String migrationSql = readMigrationSql();
            String dmlOnly = stripComments(migrationSql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE", "UPDATE SYS_ROLE");
            assertThat(stripComments(migrationSql)).doesNotContainPattern("menu_id\\s*=\\s*\\d+");
            assertThat(stripComments(migrationSql)).doesNotContainPattern("menu_id\\s+IN\\s*\\(\\s*\\d+");
            assertThat(migrationSql).doesNotContain("2226");

            // 5. 幂等：直接重放 V46 SQL 两次，节点/权限码/授权记录数均不增长
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + iovId
                    + " AND path = 'rsms' AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'iov:rsms:%'")).isEqualTo(31);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
            migrateTo("46");
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V46 生产快照同构：保留既有节点与授权、仅空值回填英文，补齐缺失节点与上级链路且幂等")
    void migrateExistingProductionSnapshot() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 100, 10, 11);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");

            // 生产快照同构：既有国地标目录 + 六类历史页面（ID 由自增分配，不硬编码）
            long legacyRsmsId = insertMenu("国地标", null, iovId, 20, "rsms",
                    null, null, "LegacyRsmsRoute", "M", "", "legacy-rsms-icon");
            // 服务端平台：path/perms 已符合共享契约，但组件/图标/路由/顺序为历史异形值，英文名非空不被覆盖
            long spId = insertMenu("服务端平台", "Custom Server Platform", legacyRsmsId, 10, "serverPlatform",
                    "iov/rsms/serverplatform/index", null, "LegacyServerPlatformRoute", "C",
                    "iov:rsms:serverPlatform:list", "legacy-server-icon");
            // 客户端平台：path/perms 已符合共享契约，英文名为空需回填，其余字段保留
            long cpId = insertMenu("客户端平台", "", legacyRsmsId, 20, "clientPlatform",
                    "iov/rsms/clientplatform/index", null, "LegacyClientPlatformRoute", "C",
                    "iov:rsms:clientPlatform:list", "legacy-client-icon");
            // 其余四类为生产历史 path/perms，V46 不改写、不复用为新契约节点，也不为其扩链授权
            long legacyVehicleId = insertMenu("上报车辆", "Legacy Reported Vehicles", legacyRsmsId, 30,
                    "reportVehicle", "iov/rsms/reportvehicle/index", null, "", "C",
                    "iov:rsms:reportVehicle:list", "legacy-vehicle-icon");
            long legacyMessageId = insertMenu("国标消息历史", "Legacy Message History", legacyRsmsId, 40,
                    "vehicleGbMessage", "iov/rsms/vehiclegbmessage/index", null, "", "C",
                    "iov:rsms:vehicleGbMessage:list", "legacy-message-icon");
            long legacyAlarmId = insertMenu("国标报警历史", "Legacy Alarm History", legacyRsmsId, 50,
                    "vehicleGbAlarm", "iov/rsms/vehiclegbalarm/index", null, "", "C",
                    "iov:rsms:vehicleGbAlarm:list", "legacy-alarm-icon");
            long legacyReportId = insertMenu("国标检测报告", "Legacy Test Reports", legacyRsmsId, 60,
                    "gbInspectionReport", "iov/rsms/gbinspectionreport/index", null, "", "C",
                    "iov:rsms:gbInspectionReport:list", "legacy-report-icon");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                // common(2) 已有车联管理授权但不应被扩权到 rsms
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
                // role 10 仅有既有服务端平台页面授权，缺国地标与车联管理上级链路
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + spId + ")");
                // role 11 仅有历史旧路径页面上报车辆授权，不应被补齐新契约链路
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (11, "
                        + legacyVehicleId + ")");
            }

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("46");

            // 1. 既有节点（含历史旧路径节点）ID/字段不变，仅空值回填英文名
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN ("
                    + legacyRsmsId + "," + spId + "," + cpId + "," + legacyVehicleId + ","
                    + legacyMessageId + "," + legacyAlarmId + "," + legacyReportId + ")")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyRsmsId
                    + " AND menu_name = '国地标' AND menu_name_en = 'National & Local Standards'"
                    + " AND parent_id = " + iovId + " AND order_num = 20 AND path = 'rsms'"
                    + " AND component IS NULL AND route_name = 'LegacyRsmsRoute'"
                    + " AND menu_type = 'M' AND perms = '' AND icon = 'legacy-rsms-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND menu_name = '服务端平台' AND menu_name_en = 'Custom Server Platform'"
                    + " AND parent_id = " + legacyRsmsId + " AND order_num = 10"
                    + " AND path = 'serverPlatform' AND component = 'iov/rsms/serverplatform/index'"
                    + " AND route_name = 'LegacyServerPlatformRoute' AND menu_type = 'C'"
                    + " AND perms = 'iov:rsms:serverPlatform:list' AND icon = 'legacy-server-icon'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + cpId
                    + " AND menu_name = '客户端平台' AND menu_name_en = 'Client Platform'"
                    + " AND parent_id = " + legacyRsmsId + " AND order_num = 20"
                    + " AND path = 'clientPlatform' AND component = 'iov/rsms/clientplatform/index'"
                    + " AND route_name = 'LegacyClientPlatformRoute' AND menu_type = 'C'"
                    + " AND perms = 'iov:rsms:clientPlatform:list' AND icon = 'legacy-client-icon'"))
                    .isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyVehicleId
                    + " AND path = 'reportVehicle' AND perms = 'iov:rsms:reportVehicle:list'"
                    + " AND menu_name_en = 'Legacy Reported Vehicles' AND order_num = 30"
                    + " AND icon = 'legacy-vehicle-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyMessageId
                    + " AND path = 'vehicleGbMessage' AND perms = 'iov:rsms:vehicleGbMessage:list'"
                    + " AND order_num = 40 AND icon = 'legacy-message-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyAlarmId
                    + " AND path = 'vehicleGbAlarm' AND perms = 'iov:rsms:vehicleGbAlarm:list'"
                    + " AND order_num = 50 AND icon = 'legacy-alarm-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyReportId
                    + " AND path = 'gbInspectionReport' AND perms = 'iov:rsms:gbInspectionReport:list'"
                    + " AND order_num = 60 AND icon = 'legacy-report-icon'")).isEqualTo(1);

            // 2. 共享契约六页面与 25 按钮全部落地；复用已存在的 server/client 页面，新增 4 页面 + 25 按钮
            long[] pageIds = assertRsmsMenuCreated(legacyRsmsId, spId, cpId);
            assertThat(pageIds[0]).isEqualTo(spId);
            assertThat(pageIds[1]).isEqualTo(cpId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 29);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS + ")")).isEqualTo(31);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS
                    + ") AND menu_type = 'C'")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS
                    + ") AND menu_type = 'F'")).isEqualTo(25);
            // 历史旧权限码保留不删除
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN ("
                    + "'iov:rsms:reportVehicle:list','iov:rsms:vehicleGbMessage:list',"
                    + "'iov:rsms:vehicleGbAlarm:list','iov:rsms:gbInspectionReport:list')")).isEqualTo(4);

            // 3. 授权：1/100 兜底 33 节点；common 保持原 1 条不扩权；role 10 补链；role 11 不受影响
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(33);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + iovId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + legacyRsmsId)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + legacyRsmsId + " OR m.perms IN (" + ALL_PERMS + "))"))
                        .isEqualTo(32);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + iovId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (" + joinIds(legacyRsmsId, pageIds) + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'iov:rsms:%')")).isZero();

            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (" + iovId + "," + legacyRsmsId + "," + spId + ")")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu WHERE perms LIKE 'iov:rsms:%'"
                    + " AND menu_id <> " + spId + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = " + legacyVehicleId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore + 68);

            // 4. 幂等：直接重放两次，节点/授权/既有字段均稳定
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + spId
                    + " AND menu_name_en = 'Custom Server Platform'"
                    + " AND component = 'iov/rsms/serverplatform/index' AND order_num = 10")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + legacyVehicleId
                    + " AND path = 'reportVehicle' AND order_num = 30")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(1);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V46 父级缺失：车联管理不存在时跳过节点创建与授权，且重放幂等")
    void skipWhenIovParentMissing() throws Exception {
        recreateDatabase();
        try {
            migrateTo("45");
            seedRoles(1, 2, 100);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'iov'")).isZero();
            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("46");

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'rsms'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'iov:rsms:%'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id IN (1, 2, 100)")).isZero();

            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore);
        } finally {
            dropDatabase();
        }
    }

    /**
     * 校验共享契约六类页面与 25 按钮结构，返回六个页面 menu_id（按 PAGES 顺序）。
     * 前两个参数可传入已存在的服务端平台/客户端平台页面 ID 进行复用校验。
     */
    private long[] assertRsmsMenuCreated(long rsmsRootId, Long... expectedReusedPageIds) throws Exception {
        long[] pageIds = new long[PAGES.size()];
        int index = 0;
        for (PageSpec page : PAGES.values()) {
            long pageId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + rsmsRootId + " AND path = '" + page.path + "'"
                    + " AND menu_type = 'C' ORDER BY menu_id LIMIT 1");
            pageIds[index] = pageId;
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsRootId
                    + " AND path = '" + page.path + "' AND menu_type = 'C'")).isEqualTo(1);
            if (expectedReusedPageIds != null && index < expectedReusedPageIds.length) {
                Long reused = expectedReusedPageIds[index];
                if (reused != null) {
                    assertThat(pageId).isEqualTo(reused);
                }
            }
            // 新建场景下断言完整默认字段；已存在场景仅断言契约 path/perms/parent 落地
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageId
                    + " AND parent_id = " + rsmsRootId
                    + " AND menu_type = 'C' AND path = '" + page.path + "'"
                    + " AND perms = '" + page.perms + "'")).isEqualTo(1);
            if (expectedReusedPageIds == null || expectedReusedPageIds.length == 0) {
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageId
                        + " AND menu_name = '" + page.name + "' AND menu_name_en = '" + page.nameEn + "'"
                        + " AND order_num = " + page.orderNum
                        + " AND component = '" + page.component + "'"
                        + " AND query IS NULL AND route_name = ''"
                        + " AND is_frame = 1 AND is_cache = 0"
                        + " AND visible = '0' AND status = '0'"
                        + " AND icon = '" + page.icon + "' AND create_by = 'admin'")).isEqualTo(1);
            } else if (index >= expectedReusedPageIds.length) {
                // 生产同构场景中新建的 4 页面仍应满足共享契约默认字段
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageId
                        + " AND menu_name = '" + page.name + "' AND order_num = " + page.orderNum
                        + " AND component = '" + page.component + "'"
                        + " AND menu_type = 'C' AND visible = '0' AND status = '0'")).isEqualTo(1);
            }

            for (String[] btn : page.buttons) {
                String perms = "iov:rsms:" + page.path + ":" + btn[0];
                long btnId = scalar("SELECT menu_id FROM sys_menu WHERE perms = '" + perms + "'");
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = '" + perms + "'"))
                        .isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + btnId
                        + " AND menu_name = '" + btn[1] + "' AND menu_name_en = '" + btn[2] + "'"
                        + " AND parent_id = " + pageId + " AND order_num = " + btn[3]
                        + " AND path = '' AND component IS NULL AND query IS NULL AND route_name = ''"
                        + " AND is_frame = 1 AND is_cache = 0"
                        + " AND menu_type = 'F' AND visible = '0' AND status = '0'"
                        + " AND perms = '" + perms + "' AND icon = '#'"
                        + " AND create_by = 'admin'")).isEqualTo(1);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + pageId
                    + " AND menu_type = 'F'")).isEqualTo(page.buttons.length);
            index++;
        }
        return pageIds;
    }

    private static String buildAllPermsSql() {
        StringBuilder builder = new StringBuilder();
        for (PageSpec page : PAGES.values()) {
            appendQuoted(builder, page.perms);
            for (String[] btn : page.buttons) {
                appendQuoted(builder, "iov:rsms:" + page.path + ":" + btn[0]);
            }
        }
        return builder.toString();
    }

    private static String buildButtonPermsSql() {
        StringBuilder builder = new StringBuilder();
        for (PageSpec page : PAGES.values()) {
            for (String[] btn : page.buttons) {
                appendQuoted(builder, "iov:rsms:" + page.path + ":" + btn[0]);
            }
        }
        return builder.toString();
    }

    private static void appendQuoted(StringBuilder builder, String value) {
        if (builder.length() > 0) {
            builder.append(',');
        }
        builder.append('\'').append(value).append('\'');
    }

    private static String joinIds(long rootId, long[] ids) {
        StringBuilder builder = new StringBuilder(String.valueOf(rootId));
        for (long id : ids) {
            builder.append(',').append(id);
        }
        return builder.toString();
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

    private static final class PageSpec {
        private final String path;
        private final String name;
        private final String nameEn;
        private final String component;
        private final String perms;
        private final String icon;
        private final int orderNum;
        private final String[][] buttons;

        private PageSpec(String path, String name, String nameEn, String component, String perms,
                         String icon, int orderNum, String[][] buttons) {
            this.path = path;
            this.name = name;
            this.nameEn = nameEn;
            this.component = component;
            this.perms = perms;
            this.icon = icon;
            this.orderNum = orderNum;
            this.buttons = buttons;
        }
    }
}
