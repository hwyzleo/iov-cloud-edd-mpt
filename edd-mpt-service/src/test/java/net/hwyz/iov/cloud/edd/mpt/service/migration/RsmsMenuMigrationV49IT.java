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
 * 车联管理 → 国地标 → 模拟平台 菜单与权限迁移集成测试（V49，
 * EDD-MPT-DSN-CR-015）。
 * <p>
 * 场景 A：V48 基线（不执行 V49）上 seed 角色 1/2/10/100 与车联管理/国地标，
 * common(2) 已有车联管理授权、role 10 已有历史授权；执行 V49 后断言模拟平台
 * 页面与 2 按钮 canonical 字段及唯一性、role 1/100 兜底 5 节点、common 零扩权、
 * role 10 保留原授权、重放幂等、纯 DML 且无硬编码 menu_id。
 * <p>
 * 场景 B1：V48 基线上页面/按钮缺失且存在同 path 不同 perms 的旧节点；执行 V49
 * 两次后补建 canonical 页面与 2 按钮、旧节点原样保留、兜底与零扩权、幂等。
 * <p>
 * 场景 B2：V48 基线上页面字段/名称损坏、已有按钮名称空/隐藏、按钮父级漂移；
 * 执行 V49 两次后自愈校正、非空自定义名称保留、空名称回填、父级回挂、幂等。
 *
 * @author hwyz_leo
 */
class RsmsMenuMigrationV49IT {

    private static final String MYSQL_HOST = env("MPT_RSMS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_RSMS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_rsms_menu_v49_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String V49_SQL = "/db/migration/V49__rsms_simulator_menu.sql";

    private static final String PAGE_PERMS = "iov:rsms:simulator:list";

    private static final String QUERY_PERMS = "iov:rsms:simulator:query";

    private static final String CONFIG_PERMS = "iov:rsms:simulator:config";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过模拟平台 V49 迁移集成测试");
    }

    @Test
    @DisplayName("场景 A：V48 基线执行 V49：模拟平台/2 按钮 canonical 唯一、兜底授权与零扩权、重放幂等")
    void verifyV48BaselineAfterV49() throws Exception {
        recreateDatabase();
        try {
            migrateTo("48");
            seedRoles(1, 2, 10, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "National & Local Standards", iovId, 20, "rsms",
                    null, null, "", "M", "", "globe");
            long legacyId = insertMenu("历史页面", "Legacy Page", rsmsId, 30, "legacyHistory",
                    "iov/rsms/legacyHistory/index", null, "", "C",
                    "iov:rsms:legacyHistory:list", "history");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + legacyId + ")");

            // V48 基线尚未执行 V49：模拟平台节点不存在
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = '" + PAGE_PERMS + "'")).isZero();

            migrateTo("49");

            long pageId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND perms = '" + PAGE_PERMS + "'");
            long queryId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + pageId
                    + " AND menu_type = 'F' AND perms = '" + QUERY_PERMS + "'");
            long configId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + pageId
                    + " AND menu_type = 'F' AND perms = '" + CONFIG_PERMS + "'");

            assertSimulatorPage(pageId, rsmsId);
            assertSimulatorButtons(pageId, queryId, configId);
            assertSimulatorPageUnique(rsmsId);
            assertSimulatorButtonsUnique(pageId);

            assertAdminChainGrants(iovId, rsmsId, pageId, queryId, configId);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = " + iovId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (" + join(rsmsId, pageId, queryId, configId) + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id = " + legacyId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (" + join(iovId, rsmsId, pageId, queryId, configId) + ")"))
                    .isZero();

            // 重放 V49 两次：节点数/授权数不变、无重复、无报错
            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String sql = readSql();
            executeSqlScript(sql);
            executeSqlScript(sql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertSimulatorPage(pageId, rsmsId);
            assertSimulatorButtons(pageId, queryId, configId);
            assertSimulatorPageUnique(rsmsId);
            assertSimulatorButtonsUnique(pageId);
            assertAdminChainGrants(iovId, rsmsId, pageId, queryId, configId);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(1);

            // 纯 DML、无 DDL、无硬编码 menu_id
            assertPureDmlWithoutHardcodedMenuId(sql);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("场景 B1：页面/按钮缺失且同 path 不同 perms 旧节点存在：补建、保留旧节点、重放两次幂等")
    void repairMissingSimulatorNodesOnV48Baseline() throws Exception {
        recreateDatabase();
        try {
            migrateTo("48");
            seedRoles(1, 2, 10, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "National & Local Standards", iovId, 20, "rsms",
                    null, null, "", "M", "", "globe");
            long legacyId = insertMenu("历史页面", "Legacy Page", rsmsId, 30, "legacyHistory",
                    "iov/rsms/legacyHistory/index", null, "", "C",
                    "iov:rsms:legacyHistory:list", "history");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + legacyId + ")");
            // 同 path 不同 perms 的历史重复节点：本 CR 不删除、不改写
            long oldSimulatorId = insertMenu("旧模拟平台", "Old Simulator", rsmsId, 40, "simulator",
                    "iov/rsms/oldSimulator/index", null, "", "C",
                    "iov:rsms:oldSimulator:list", "legacy-monitor");

            String sql = readSql();
            executeSqlScript(sql);
            int menuCountFirst = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountFirst = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(sql);

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountFirst);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountFirst);

            long pageId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + rsmsId
                    + " AND menu_type = 'C' AND path = 'simulator' AND perms = '" + PAGE_PERMS + "'");
            assertThat(pageId).isNotEqualTo(oldSimulatorId);
            long queryId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + pageId
                    + " AND menu_type = 'F' AND perms = '" + QUERY_PERMS + "'");
            long configId = scalar("SELECT menu_id FROM sys_menu WHERE parent_id = " + pageId
                    + " AND menu_type = 'F' AND perms = '" + CONFIG_PERMS + "'");

            assertSimulatorPage(pageId, rsmsId);
            assertSimulatorButtons(pageId, queryId, configId);
            assertSimulatorPageUnique(rsmsId);
            assertSimulatorButtonsUnique(pageId);
            // 旧节点原样保留
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + oldSimulatorId
                    + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                    + " AND path = 'simulator' AND component = 'iov/rsms/oldSimulator/index'"
                    + " AND perms = 'iov:rsms:oldSimulator:list'"
                    + " AND menu_name = '旧模拟平台' AND menu_name_en = 'Old Simulator'"
                    + " AND order_num = 40 AND visible = '0' AND status = '0'"
                    + " AND icon = 'legacy-monitor'")).isEqualTo(1);

            assertAdminChainGrants(iovId, rsmsId, pageId, queryId, configId);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id = " + oldSimulatorId)).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100"
                    + " AND menu_id = " + oldSimulatorId)).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(1);

            assertPureDmlWithoutHardcodedMenuId(sql);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("场景 B2：页面损坏/按钮名称空/按钮父级漂移：自愈校正、名称保留与回填、重放两次幂等")
    void repairDamagedSimulatorPageAndDriftedButtons() throws Exception {
        recreateDatabase();
        try {
            migrateTo("48");
            seedRoles(1, 2, 10, 100);
            long iovId = insertMenu("车联管理", "Vehicle Connectivity Management", 0L, 18, "iov",
                    null, null, "", "M", "", "radio-tower");
            long rsmsId = insertMenu("国地标", "National & Local Standards", iovId, 20, "rsms",
                    null, null, "", "M", "", "globe");
            long legacyId = insertMenu("历史页面", "Legacy Page", rsmsId, 30, "legacyHistory",
                    "iov/rsms/legacyHistory/index", null, "", "C",
                    "iov:rsms:legacyHistory:list", "history");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + iovId + ")");
            executeUpdate("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, " + legacyId + ")");

            // 既有 canonical perms 页面，但字段漂移、隐藏停用、中文自定义名非空、英文名为空
            long pageId = insertMenu("自定义模拟平台", "", rsmsId, 99, "oldSimulator",
                    "iov/rsms/oldSimulator/index", null, "", "C", PAGE_PERMS, "legacy-icon");
            executeUpdate("UPDATE sys_menu SET visible = '1', status = '1', is_frame = 0, is_cache = 1"
                    + " WHERE menu_id = " + pageId);
            // 已有查询按钮名称/英文名为空、隐藏停用、顺序错误
            long queryId = insertMenu("", "", pageId, 99, "", null, null, "", "F", QUERY_PERMS, "#");
            executeUpdate("UPDATE sys_menu SET visible = '1', status = '1' WHERE menu_id = " + queryId);
            // 已有切换策略按钮父级漂移到国地标目录、名称非空自定义/英文为空、隐藏停用
            long configId = insertMenu("自定义切换策略", "", rsmsId, 99, "", null, null, "",
                    "F", CONFIG_PERMS, "#");
            executeUpdate("UPDATE sys_menu SET visible = '1', status = '1' WHERE menu_id = " + configId);
            // 其他页面按钮不应被改动
            long otherButtonId = insertMenu("历史查询", "Legacy Query", legacyId, 1, "", null, null, "",
                    "F", "iov:rsms:legacyHistory:query", "#");
            executeUpdate("UPDATE sys_menu SET visible = '1', status = '1' WHERE menu_id = " + otherButtonId);

            String sql = readSql();
            executeSqlScript(sql);
            int menuCountFirst = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountFirst = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(sql);

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountFirst);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountFirst);

            // 页面同一行自愈，保留既有非空中文名/图标，空英文名回填
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageId
                    + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                    + " AND path = 'simulator' AND component = 'iov/rsms/simulator/index'"
                    + " AND perms = '" + PAGE_PERMS + "'"
                    + " AND menu_name = '自定义模拟平台' AND menu_name_en = 'Simulator Platform'"
                    + " AND order_num = 7 AND visible = '0' AND status = '0'"
                    + " AND is_frame = 1 AND is_cache = 0 AND icon = 'legacy-icon'")).isEqualTo(1);
            assertSimulatorPageUnique(rsmsId);

            // 查询按钮同一行校正并回填空名称
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + queryId
                    + " AND parent_id = " + pageId + " AND menu_type = 'F'"
                    + " AND perms = '" + QUERY_PERMS + "'"
                    + " AND menu_name = '查看' AND menu_name_en = 'Query'"
                    + " AND order_num = 1 AND visible = '0' AND status = '0'")).isEqualTo(1);
            // 切换策略按钮找回并回挂到页面，保留非空中文自定义名、回填空英文名
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + configId
                    + " AND parent_id = " + pageId + " AND menu_type = 'F'"
                    + " AND perms = '" + CONFIG_PERMS + "'"
                    + " AND menu_name = '自定义切换策略' AND menu_name_en = 'Switch Policy'"
                    + " AND order_num = 2 AND visible = '0' AND status = '0'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = '" + CONFIG_PERMS + "'"))
                    .isEqualTo(1);
            assertSimulatorButtonsUnique(pageId);

            // 其他页面按钮不被改动
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + otherButtonId
                    + " AND parent_id = " + legacyId + " AND menu_type = 'F'"
                    + " AND perms = 'iov:rsms:legacyHistory:query'"
                    + " AND menu_name = '历史查询' AND menu_name_en = 'Legacy Query'"
                    + " AND order_num = 1 AND visible = '1' AND status = '1'")).isEqualTo(1);

            assertAdminChainGrants(iovId, rsmsId, pageId, queryId, configId);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(1);

            assertPureDmlWithoutHardcodedMenuId(sql);
        } finally {
            dropDatabase();
        }
    }

    private void assertSimulatorPage(long pageId, long rsmsId) throws Exception {
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + pageId
                + " AND parent_id = " + rsmsId + " AND menu_type = 'C'"
                + " AND path = 'simulator' AND component = 'iov/rsms/simulator/index'"
                + " AND perms = '" + PAGE_PERMS + "'"
                + " AND menu_name = '模拟平台' AND menu_name_en = 'Simulator Platform'"
                + " AND order_num = 7 AND visible = '0' AND status = '0'"
                + " AND is_frame = 1 AND is_cache = 0 AND icon = 'monitor'")).isEqualTo(1);
    }

    private void assertSimulatorPageUnique(long rsmsId) throws Exception {
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                + " AND menu_type = 'C' AND perms = '" + PAGE_PERMS + "'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + rsmsId
                + " AND menu_type = 'C' AND path = 'simulator'"
                + " AND component = 'iov/rsms/simulator/index' AND perms = '" + PAGE_PERMS + "'"))
                .isEqualTo(1);
    }

    private void assertSimulatorButtons(long pageId, long queryId, long configId) throws Exception {
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + queryId
                + " AND parent_id = " + pageId + " AND menu_type = 'F'"
                + " AND perms = '" + QUERY_PERMS + "'"
                + " AND menu_name = '查看' AND menu_name_en = 'Query'"
                + " AND order_num = 1 AND visible = '0' AND status = '0'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + configId
                + " AND parent_id = " + pageId + " AND menu_type = 'F'"
                + " AND perms = '" + CONFIG_PERMS + "'"
                + " AND menu_name = '切换策略' AND menu_name_en = 'Switch Policy'"
                + " AND order_num = 2 AND visible = '0' AND status = '0'")).isEqualTo(1);
    }

    private void assertSimulatorButtonsUnique(long pageId) throws Exception {
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = '" + QUERY_PERMS + "'"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms = '" + CONFIG_PERMS + "'"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + pageId
                + " AND menu_type = 'F'")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + pageId
                + " AND menu_type = 'F' AND perms IN ('" + QUERY_PERMS + "','" + CONFIG_PERMS + "')"))
                .isEqualTo(2);
    }

    private void assertAdminChainGrants(long iovId, long rsmsId, long pageId,
                                        long queryId, long configId) throws Exception {
        for (long roleId : new long[]{1L, 100L}) {
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                    + " AND menu_id IN (" + join(iovId, rsmsId, pageId, queryId, configId) + ")"))
                    .isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                    + " AND menu_id = " + iovId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                    + " AND menu_id = " + rsmsId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                    + " AND menu_id = " + pageId)).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                    + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                    + " WHERE rm.role_id = " + roleId + " AND m.menu_type = 'F'"
                    + " AND m.parent_id = " + pageId
                    + " AND m.perms IN ('" + QUERY_PERMS + "','" + CONFIG_PERMS + "')"))
                    .isEqualTo(2);
        }
    }

    private void assertPureDmlWithoutHardcodedMenuId(String sql) {
        String dmlOnly = stripComments(sql).toUpperCase();
        assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE", "UPDATE SYS_ROLE");
        assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s*=\\s*\\d+");
        assertThat(stripComments(sql)).doesNotContainPattern("menu_id\\s+IN\\s*\\(\\s*\\d+");
        assertThat(sql).contains("iov/rsms/simulator/index", PAGE_PERMS, QUERY_PERMS, CONFIG_PERMS);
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
        try (InputStream inputStream = getClass().getResourceAsStream(V49_SQL)) {
            assertThat(inputStream).as("classpath 迁移脚本应存在: " + V49_SQL).isNotNull();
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

    private void executeUpdate(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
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
