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
 * 售后服务 / 服务网络管理菜单权限迁移集成测试（V44，
 * EDD-MPT-REQ/DSN-CR-011，UFR-12-015）。
 * <p>
 * 场景 A（空基线）：Flyway 迁移至 V43（V44 前置链）并预置角色 1/2/100，断言无 afs 节点与权限码；
 * 执行 V44 后新增 1 目录 + 1 页面 + 5 按钮（共 7 节点），权限码恰为 6 条
 * （afs:serviceNetwork:info:{list,query,add,edit} + afs:serviceNetwork:accept:{pause,resume}），
 * 目录/页面/按钮字段与中英文名正确，角色 1/100 各获 7 节点授权，common(2) 零新增；
 * 连续重放 V44 两次无重复节点/授权；脚本纯 DML 无 DDL。
 * <p>
 * 场景 B1（既有业务菜单/授权同构）：在 V43 已创建的组织管理/门店管理等业务节点基础上预置
 * 其他业务节点与既有授权，执行 V44 后既有菜单/授权零变更，新增 afs 7 节点与授权正确，
 * common(2) 不扩权；重放幂等。
 * <p>
 * 场景 B2（预置已存在 afs 节点与缺上级目录角色）：预置 售后服务/服务网络管理/5 按钮
 * （缺 menu_name_en 或部分为空/非空）及拥有页面或按钮但缺上级目录的角色，执行 V44 后仅空值
 * 回填英文名、不重复创建、不覆盖既有字段，既有页面/按钮角色补齐页面与售后服务目录链路，
 * common(2) 零新增；重放幂等。
 *
 * @author hwyz_leo
 */
class AfsServiceNetworkMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_AFS_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_AFS_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_afs_service_network_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V44__afs_service_network_menu_permissions.sql";

    private static final String ALL_PERMS = "'afs:serviceNetwork:info:list',"
            + "'afs:serviceNetwork:info:query','afs:serviceNetwork:info:add',"
            + "'afs:serviceNetwork:info:edit','afs:serviceNetwork:accept:pause',"
            + "'afs:serviceNetwork:accept:resume'";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过服务网络管理菜单迁移集成测试");
    }

    @Test
    @DisplayName("V44 空基线：新增 1 目录 + 1 页面 + 5 按钮与 6 条权限码，授权 1/100 且可重复执行")
    void migrateFromEmptyBaseline() throws Exception {
        recreateDatabase();
        try {
            migrateTo("43");
            seedRoles(1, 2, 100);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'afs'"
                    + " AND menu_type = 'M'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'serviceNetwork'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'")).isZero();

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");

            migrateTo("44");

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 7);

            long afsRoot = assertAfsMenuCreated();

            // 权限码恰为 6 条（页面 info:list + 5 按钮）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'")).isEqualTo(6);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu WHERE perms LIKE 'afs:%'"))
                    .isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS + ")"))
                    .isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms = 'afs:serviceNetwork:info:list'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + ALL_PERMS + ")")).isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms = 'afs:serviceNetwork:info:list'")).isZero();

            long servicePage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + afsRoot + " AND path = 'serviceNetwork' AND menu_type = 'C'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + servicePage
                    + " AND menu_type = 'F'")).isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + afsRoot
                    + " OR perms LIKE 'afs:%'")).isEqualTo(7);

            // 角色 1/100 各获 7 节点授权，common(2) 零新增
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id = " + afsRoot)).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + afsRoot + " OR m.perms LIKE 'afs:%')")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            // 纯 DML 无 DDL
            String migrationSql = readMigrationSql();
            String dmlOnly = stripComments(migrationSql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE");

            // 幂等：连续重放 V44 两次无重复节点/授权
            int menuCountAfterV44 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV44 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'afs'"
                    + " AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + afsRoot
                    + " AND path = 'serviceNetwork' AND menu_type = 'C'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + servicePage
                    + " AND menu_type = 'F'")).isEqualTo(5);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'")).isEqualTo(6);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + afsRoot + " OR m.perms LIKE 'afs:%')")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V44 既有业务菜单同构：既有组织/门店菜单与授权零变更，新增 afs 7 节点且 common 不扩权")
    void migrateWithExistingBusinessMenus() throws Exception {
        recreateDatabase();
        try {
            migrateTo("43");
            seedRoles(1, 2, 100);

            long orgRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'");
            long dealershipRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + orgRoot + " AND path = 'dealership' AND menu_type = 'M'");
            long infoPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + dealershipRoot + " AND path = 'info' AND menu_type = 'C'");
            insertMenu(2099L, "数字底座", "Digital Foundation", 0L, 40, "edd",
                    null, null, "", "M", "", "layers");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 2099)");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 2099)");
            }

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("44");

            // 1. 既有业务节点与授权零变更
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 7);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'")).isEqualTo(orgRoot);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + orgRoot + " AND path = 'dealership' AND menu_type = 'M'"))
                    .isEqualTo(dealershipRoot);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + dealershipRoot + " AND path = 'info' AND menu_type = 'C'"))
                    .isEqualTo(infoPage);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2075")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id = 2099")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = 2099")).isEqualTo(1);
            // V44 不修改既有组织/门店域授权（V43 在角色预置前已执行，无组织域授权）
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id IN (" + orgRoot + "," + dealershipRoot + "," + infoPage + ")")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100"
                    + " AND menu_id IN (" + orgRoot + "," + dealershipRoot + "," + infoPage + ")")).isZero();

            // 2. 新增 afs 7 节点与授权正确
            long afsRoot = assertAfsMenuCreated();
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = " + afsRoot + " OR m.perms LIKE 'afs:%')")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1")).isEqualTo(8);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (SELECT menu_id FROM sys_menu"
                    + " WHERE menu_id = " + afsRoot + " OR perms LIKE 'afs:%')")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore + 14);

            // 3. 重放幂等
            int menuCountAfterV44 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV44 = count("SELECT COUNT(*) FROM sys_role_menu");
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'")).isEqualTo(6);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V44 已存在 afs 节点：仅空值回填英文名、不重复创建/覆盖字段，并补齐页面/按钮角色目录链路")
    void migrateWithExistingAfsNodesAndLinkRoles() throws Exception {
        recreateDatabase();
        try {
            migrateTo("43");
            seedRoles(1, 2, 100, 20, 21);

            long orgRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'");
            long dealershipRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + orgRoot + " AND path = 'dealership' AND menu_type = 'M'");
            long infoPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + dealershipRoot + " AND path = 'info' AND menu_type = 'C'");
            insertMenu(2099L, "数字底座", "Digital Foundation", 0L, 40, "edd",
                    null, null, "", "M", "", "layers");

            // 预置已存在的 afs 节点（含缺省/空英文名与一条既有非空英文名，字段为生产异形值）
            insertMenu(3001L, "售后服务", null, 0L, 99, "afs",
                    null, null, "LegacyAfsRoute", "M", "", "legacy-afs-icon");
            insertMenu(3002L, "服务网络管理", "", 3001L, 42, "serviceNetwork",
                    "legacy/serviceNetwork/index", null, "LegacyNetworkRoute", "C",
                    "afs:serviceNetwork:info:list", "legacy-network-icon");
            insertMenu(3003L, "服务网络查询", null, 3002L, 11, "",
                    null, null, "", "F", "afs:serviceNetwork:info:query", "#");
            insertMenu(3004L, "服务网络新增", "Custom Add", 3002L, 12, "",
                    null, null, "", "F", "afs:serviceNetwork:info:add", "#");
            insertMenu(3005L, "服务网络修改", "", 3002L, 13, "",
                    null, null, "", "F", "afs:serviceNetwork:info:edit", "#");
            insertMenu(3006L, "暂停接单", null, 3002L, 14, "",
                    null, null, "", "F", "afs:serviceNetwork:accept:pause", "#");
            insertMenu(3007L, "恢复接单", null, 3002L, 15, "",
                    null, null, "", "F", "afs:serviceNetwork:accept:resume", "#");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 2099)");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 2099)");
                // role 20 仅有页面授权、缺售后服务目录
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (20, 3002)");
                // role 21 仅有修改按钮授权、缺页面与售后服务目录
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (21, 3005)");
            }

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("44");

            // 1. 不重复创建节点，节点数与 ID 不变
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN"
                    + " (3001,3002,3003,3004,3005,3006,3007)")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'afs'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'serviceNetwork'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3001"
                    + " OR perms LIKE 'afs:%'")).isEqualTo(7);

            // 2. 仅空值回填 menu_name_en，既有非空值与既有字段不被修改
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3001"
                    + " AND menu_name = '售后服务' AND menu_name_en = 'After-sales Service'"
                    + " AND parent_id = 0 AND order_num = 99 AND path = 'afs'"
                    + " AND component IS NULL AND query IS NULL AND route_name = 'LegacyAfsRoute'"
                    + " AND is_frame = 1 AND is_cache = 0 AND menu_type = 'M'"
                    + " AND visible = '0' AND status = '0' AND perms = ''"
                    + " AND icon = 'legacy-afs-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3002"
                    + " AND menu_name = '服务网络管理'"
                    + " AND menu_name_en = 'Service Network Management'"
                    + " AND parent_id = 3001 AND order_num = 42 AND path = 'serviceNetwork'"
                    + " AND component = 'legacy/serviceNetwork/index'"
                    + " AND query IS NULL AND route_name = 'LegacyNetworkRoute'"
                    + " AND menu_type = 'C' AND perms = 'afs:serviceNetwork:info:list'"
                    + " AND icon = 'legacy-network-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3003"
                    + " AND parent_id = 3002 AND order_num = 11"
                    + " AND menu_name_en = 'Service Network Query'"
                    + " AND perms = 'afs:serviceNetwork:info:query'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3004"
                    + " AND parent_id = 3002 AND order_num = 12"
                    + " AND menu_name_en = 'Custom Add'"
                    + " AND perms = 'afs:serviceNetwork:info:add'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3005"
                    + " AND parent_id = 3002 AND order_num = 13"
                    + " AND menu_name_en = 'Service Network Edit'"
                    + " AND perms = 'afs:serviceNetwork:info:edit'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3006"
                    + " AND parent_id = 3002 AND order_num = 14"
                    + " AND menu_name_en = 'Pause Accepting'"
                    + " AND perms = 'afs:serviceNetwork:accept:pause'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3007"
                    + " AND parent_id = 3002 AND order_num = 15"
                    + " AND menu_name_en = 'Resume Accepting'"
                    + " AND perms = 'afs:serviceNetwork:accept:resume'")).isEqualTo(1);

            // 3. 既有业务节点与授权不变
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'")).isEqualTo(orgRoot);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + orgRoot + " AND path = 'dealership' AND menu_type = 'M'"))
                    .isEqualTo(dealershipRoot);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + dealershipRoot + " AND path = 'info' AND menu_type = 'C'"))
                    .isEqualTo(infoPage);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id = 2099")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = 2099")).isEqualTo(1);

            // 4. 角色 1/100 获 7 节点授权；role 20 补目录；role 21 补页面与目录；common 不扩权
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id = 3001 OR m.perms LIKE 'afs:%')")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1")).isEqualTo(8);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 20")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 20"
                    + " AND menu_id IN (3001,3002)")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 20"
                    + " AND menu_id IN (3003,3004,3005,3006,3007)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 21")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 21"
                    + " AND menu_id IN (3001,3002,3005)")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 21"
                    + " AND menu_id IN (3003,3004,3006,3007)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (3001,3002,3003,3004,3005,3006,3007)")).isZero();

            // 5. 重放幂等：节点/授权数与回填结果稳定
            int menuCountAfterV44 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV44 = count("SELECT COUNT(*) FROM sys_role_menu");
            assertThat(roleMenuCountAfterV44).isEqualTo(roleMenuCountBefore + 17);
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV44);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3001"
                    + " AND menu_name_en = 'After-sales Service'"
                    + " AND route_name = 'LegacyAfsRoute' AND order_num = 99")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3002"
                    + " AND menu_name_en = 'Service Network Management'"
                    + " AND component = 'legacy/serviceNetwork/index'"
                    + " AND route_name = 'LegacyNetworkRoute' AND order_num = 42")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 3004"
                    + " AND menu_name_en = 'Custom Add'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 20")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 21")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
        } finally {
            dropDatabase();
        }
    }

    /**
     * 校验 V44 空基线/既有业务菜单场景下新建的 afs 节点结构，并返回售后服务目录 menu_id。
     */
    private long assertAfsMenuCreated() throws Exception {
        long afsRoot = scalar("SELECT menu_id FROM sys_menu"
                + " WHERE parent_id = 0 AND path = 'afs' AND menu_type = 'M'");
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + afsRoot
                + " AND menu_name = '售后服务' AND menu_name_en = 'After-sales Service'"
                + " AND parent_id = 0 AND order_num = 35 AND path = 'afs'"
                + " AND component IS NULL AND query IS NULL AND route_name = ''"
                + " AND is_frame = 1 AND is_cache = 0"
                + " AND menu_type = 'M' AND visible = '0' AND status = '0'"
                + " AND perms = '' AND icon = 'wrench' AND create_by = 'admin'")).isEqualTo(1);

        long servicePage = scalar("SELECT menu_id FROM sys_menu"
                + " WHERE parent_id = " + afsRoot + " AND path = 'serviceNetwork' AND menu_type = 'C'");
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + servicePage
                + " AND menu_name = '服务网络管理'"
                + " AND menu_name_en = 'Service Network Management'"
                + " AND parent_id = " + afsRoot + " AND order_num = 1 AND path = 'serviceNetwork'"
                + " AND component = 'afs/serviceNetwork/index' AND query IS NULL AND route_name = ''"
                + " AND is_frame = 1 AND is_cache = 0"
                + " AND menu_type = 'C' AND visible = '0' AND status = '0'"
                + " AND perms = 'afs:serviceNetwork:info:list' AND icon = 'network'"
                + " AND create_by = 'admin'")).isEqualTo(1);

        assertFButton(servicePage, "afs:serviceNetwork:info:query",
                "服务网络查询", "Service Network Query", 1);
        assertFButton(servicePage, "afs:serviceNetwork:info:add",
                "服务网络新增", "Service Network Add", 2);
        assertFButton(servicePage, "afs:serviceNetwork:info:edit",
                "服务网络修改", "Service Network Edit", 3);
        assertFButton(servicePage, "afs:serviceNetwork:accept:pause",
                "暂停接单", "Pause Accepting", 4);
        assertFButton(servicePage, "afs:serviceNetwork:accept:resume",
                "恢复接单", "Resume Accepting", 5);
        return afsRoot;
    }

    private void assertFButton(long parentId, String perms,
                               String menuName, String menuNameEn, int orderNum) throws Exception {
        long menuId = scalar("SELECT menu_id FROM sys_menu WHERE perms = '" + perms + "' AND menu_type = 'F'");
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + menuId
                + " AND menu_name = '" + menuName + "' AND menu_name_en = '" + menuNameEn + "'"
                + " AND parent_id = " + parentId + " AND order_num = " + orderNum
                + " AND path = '' AND component IS NULL AND query IS NULL AND route_name = ''"
                + " AND is_frame = 1 AND is_cache = 0"
                + " AND menu_type = 'F' AND visible = '0' AND status = '0'"
                + " AND perms = '" + perms + "' AND icon = '#'"
                + " AND create_by = 'admin'")).isEqualTo(1);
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

    private void insertMenu(long menuId, String menuName, String menuNameEn, long parentId, int orderNum,
                            String path, String component, String query, String routeName,
                            String menuType, String perms, String icon) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO sys_menu (menu_id, menu_name, menu_name_en, parent_id, order_num, path, "
                             + "component, query, route_name, is_frame, is_cache, menu_type, visible, status, "
                             + "perms, icon, create_by, create_time) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?, '0', '0', ?, ?, 'admin', NOW())")) {
            statement.setLong(1, menuId);
            statement.setString(2, menuName);
            statement.setString(3, menuNameEn);
            statement.setLong(4, parentId);
            statement.setInt(5, orderNum);
            statement.setString(6, path);
            statement.setString(7, component);
            statement.setString(8, query);
            statement.setString(9, routeName);
            statement.setString(10, menuType);
            statement.setString(11, perms);
            statement.setString(12, icon);
            statement.executeUpdate();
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
