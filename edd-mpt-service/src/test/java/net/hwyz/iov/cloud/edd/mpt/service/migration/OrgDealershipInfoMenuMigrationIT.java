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
 * 组织管理 / 门店管理 / 门店信息管理菜单权限基线迁移集成测试（V43，
 * EDD-MPT-REQ/DSN-CR-009，UFR-12-015）。
 * <p>
 * 场景 A（空基线）：Flyway 迁移至 V42（图标统一脚本）并预置角色 1/2/100，
 * 断言不存在 org/dealership/info 节点；执行 V43 后新增 2 目录 + 1 页面 + 6 按钮（共 9 节点、
 * 7 条 org:dealership:info:* 权限码），字段/英文名/父子关系正确，角色 1/100 各获 9 节点授权，
 * common(2) 零新增；连续重放 V43 两次无重复节点/授权；脚本纯 DML 无 DDL。
 * <p>
 * 场景 B（生产快照同构）：迁移至 V42 后预置既有 组织管理(2075)、门店管理(2113)、
 * 门店信息管理(2076) 与 6 按钮(2077~2082) 及既有授权行（含拥有页面/按钮但缺上级目录的角色），
 * 执行 V43 后断言节点 ID 与数量不变、既有字段未被修改、缺失英文名回填且非空值不被覆盖、
 * 角色 1/100 获得 9 节点授权、原授权保留、common(2) 不扩权、已有页面/按钮角色补齐上级链路，
 * 且重复执行幂等。
 *
 * @author hwyz_leo
 */
class OrgDealershipInfoMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_ORG_DEALERSHIP_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_ORG_DEALERSHIP_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_org_dealership_info_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V43__org_dealership_info_menu_baseline.sql";

    private static final String ALL_PERMS = "'org:dealership:info:list','org:dealership:info:query',"
            + "'org:dealership:info:add','org:dealership:info:edit',"
            + "'org:dealership:info:remove','org:dealership:info:export',"
            + "'org:dealership:info:import'";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过门店信息管理菜单迁移集成测试");
    }

    @Test
    @DisplayName("V43 空基线：新增 2 目录 + 1 页面 + 6 按钮与 7 条权限码，授权 1/100 且可重复执行")
    void migrateFromEmptyBaseline() throws Exception {
        recreateDatabase();
        try {
            migrateTo("42");
            seedRoles(1, 2, 100);

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'org'"
                    + " AND menu_type = 'M'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'org:dealership:info:%'")).isZero();

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");

            migrateTo("43");

            // 1. 一级目录：组织管理（M，parent_id=0，order_num=30，path=org）
            long orgRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'org' AND menu_type = 'M'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + orgRoot
                    + " AND menu_name = '组织管理' AND menu_name_en = 'Organization Management'"
                    + " AND parent_id = 0 AND order_num = 30 AND path = 'org'"
                    + " AND component IS NULL AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'M' AND visible = '0' AND status = '0'"
                    + " AND perms = '' AND icon = 'building-2' AND create_by = 'admin'")).isEqualTo(1);

            // 2. 二级目录：门店管理（M，父级=组织管理，order_num=20，path=dealership）
            long dealershipRoot = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + orgRoot + " AND path = 'dealership' AND menu_type = 'M'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + dealershipRoot
                    + " AND menu_name = '门店管理' AND menu_name_en = 'Store Management'"
                    + " AND parent_id = " + orgRoot + " AND order_num = 20 AND path = 'dealership'"
                    + " AND component IS NULL AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'M' AND visible = '0' AND status = '0'"
                    + " AND perms = '' AND icon = 'store' AND create_by = 'admin'")).isEqualTo(1);

            // 3. 页面：门店信息管理（C，父级=门店管理，order_num=10，path=info）
            long infoPage = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = " + dealershipRoot + " AND path = 'info' AND menu_type = 'C'");
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + infoPage
                    + " AND menu_name = '门店信息管理'"
                    + " AND menu_name_en = 'Store Information Management'"
                    + " AND parent_id = " + dealershipRoot + " AND order_num = 10 AND path = 'info'"
                    + " AND component = 'org/dealership/info/index'"
                    + " AND query IS NULL AND route_name = ''"
                    + " AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'C' AND visible = '0' AND status = '0'"
                    + " AND perms = 'org:dealership:info:list' AND icon = 'store'"
                    + " AND create_by = 'admin'")).isEqualTo(1);

            // 4. 6 个按钮（F）：父级=门店信息管理页面，order_num 1~6
            long btnQuery = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:query'");
            long btnAdd = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:add'");
            long btnEdit = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:edit'");
            long btnRemove = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:remove'");
            long btnExport = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:export'");
            long btnImport = scalar("SELECT menu_id FROM sys_menu WHERE perms = 'org:dealership:info:import'");
            assertFButton(infoPage, btnQuery, "org:dealership:info:query",
                    "门店查询", "Dealership Query", 1);
            assertFButton(infoPage, btnAdd, "org:dealership:info:add",
                    "门店新增", "Dealership Add", 2);
            assertFButton(infoPage, btnEdit, "org:dealership:info:edit",
                    "门店修改", "Dealership Edit", 3);
            assertFButton(infoPage, btnRemove, "org:dealership:info:remove",
                    "门店删除", "Dealership Remove", 4);
            assertFButton(infoPage, btnExport, "org:dealership:info:export",
                    "门店导出", "Dealership Export", 5);
            assertFButton(infoPage, btnImport, "org:dealership:info:import",
                    "门店导入", "Dealership Import", 6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + infoPage
                    + " AND menu_type = 'F'")).isEqualTo(6);

            // 5. 新增节点数 9，权限码恰为 7 条
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 9);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN (" + orgRoot + ","
                    + dealershipRoot + "," + infoPage + ") OR perms LIKE 'org:dealership:info:%'"))
                    .isEqualTo(9);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'org:dealership:info:%'"))
                    .isEqualTo(7);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu"
                    + " WHERE perms LIKE 'org:dealership:info:%'")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS + ")"))
                    .isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms = 'org:dealership:info:list'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + ALL_PERMS + ")")).isEqualTo(6);

            // 6. 角色 1/100 各获全部 9 个节点授权；common(2) 零新增
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + orgRoot + "," + dealershipRoot + "," + infoPage + ")")).isEqualTo(3);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id IN (" + orgRoot + "," + dealershipRoot + "," + infoPage + ")"
                        + " OR m.perms LIKE 'org:dealership:info:%')")).isEqualTo(9);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            // 7. 纯 DML 无 DDL
            String migrationSql = readMigrationSql();
            String dmlOnly = stripComments(migrationSql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE");

            // 8. 幂等：直接重放 V43 SQL 两次，菜单/权限码/授权记录数均不增长
            int menuCountAfterV43 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV43 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV43);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV43);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'org'"
                    + " AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + orgRoot
                    + " AND path = 'dealership' AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + dealershipRoot
                    + " AND path = 'info' AND menu_type = 'C'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + infoPage
                    + " AND menu_type = 'F'")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'org:dealership:info:%'"))
                    .isEqualTo(7);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.menu_id IN (" + orgRoot + "," + dealershipRoot + "," + infoPage + ")"
                        + " OR m.perms LIKE 'org:dealership:info:%')")).isEqualTo(9);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V43 生产快照同构：保留既有节点字段与授权，空英文名回填并补齐角色上级链路且幂等")
    void migrateExistingProductionSnapshot() throws Exception {
        recreateDatabase();
        try {
            migrateTo("42");
            seedRoles(1, 2, 100, 10, 11, 12);

            // 既有非 afs 业务节点 + 生产快照同构节点（显式 menu_id 2075/2113/2076/2077~2082）
            insertMenu(2099L, "数字底座", "Digital Foundation", 0L, 40, "edd",
                    null, null, "", "M", "", "layers");
            insertMenu(2075L, "组织管理", null, 0L, 77, "org",
                    null, null, "", "M", "", "legacy-org-icon");
            insertMenu(2113L, "门店管理", "", 2075L, 88, "dealership",
                    null, null, "", "M", "", "legacy-dealership-icon");
            insertMenu(2076L, "门店信息管理", null, 2113L, 66, "info",
                    "org/dealership/info/index", null, "LegacyInfoRoute", "C",
                    "org:dealership:info:list", "legacy-info-icon");
            insertMenu(2077L, "门店查询", null, 2076L, 1, "",
                    null, null, "", "F", "org:dealership:info:query", "#");
            insertMenu(2078L, "门店新增", "", 2076L, 2, "",
                    null, null, "", "F", "org:dealership:info:add", "#");
            insertMenu(2079L, "门店修改", "Custom Dealership Edit", 2076L, 3, "",
                    null, null, "", "F", "org:dealership:info:edit", "#");
            insertMenu(2080L, "门店删除", null, 2076L, 4, "",
                    null, null, "", "F", "org:dealership:info:remove", "#");
            insertMenu(2081L, "门店导出", "", 2076L, 5, "",
                    null, null, "", "F", "org:dealership:info:export", "#");
            insertMenu(2082L, "门店导入", null, 2076L, 6, "",
                    null, null, "", "F", "org:dealership:info:import", "#");

            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                // role 1 既有 edd 授权；role 2（common）既有 edd 授权
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 2099)");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 2099)");
                // role 10 仅有页面授权、缺上级目录
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (10, 2076)");
                // role 11 仅有按钮授权、缺上级目录
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (11, 2080)");
                // role 12 仅有 edd 授权，与门店无关
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (12, 2099)");
            }

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("43");

            // 1. 节点 ID 与数量不变（仅补英文名/授权，不新增节点）
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore + 22);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN"
                    + " (2075,2113,2076,2077,2078,2079,2080,2081,2082)")).isEqualTo(9);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 0 AND path = 'org'"
                    + " AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 2075"
                    + " AND path = 'dealership' AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 2113"
                    + " AND path = 'info' AND menu_type = 'C'")).isEqualTo(1);

            // 2. 既有 menu_name/component/path/perms/order/icon/route_name 未被修改
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2075"
                    + " AND menu_name = '组织管理' AND parent_id = 0 AND order_num = 77"
                    + " AND path = 'org' AND menu_type = 'M' AND perms = ''"
                    + " AND icon = 'legacy-org-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2113"
                    + " AND menu_name = '门店管理' AND parent_id = 2075 AND order_num = 88"
                    + " AND path = 'dealership' AND menu_type = 'M' AND perms = ''"
                    + " AND icon = 'legacy-dealership-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2076"
                    + " AND menu_name = '门店信息管理' AND parent_id = 2113 AND order_num = 66"
                    + " AND path = 'info' AND component = 'org/dealership/info/index'"
                    + " AND route_name = 'LegacyInfoRoute' AND menu_type = 'C'"
                    + " AND perms = 'org:dealership:info:list'"
                    + " AND icon = 'legacy-info-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2077"
                    + " AND menu_name = '门店查询' AND parent_id = 2076 AND order_num = 1"
                    + " AND path = '' AND component IS NULL AND menu_type = 'F'"
                    + " AND perms = 'org:dealership:info:query'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2082"
                    + " AND menu_name = '门店导入' AND parent_id = 2076 AND order_num = 6"
                    + " AND path = '' AND component IS NULL AND menu_type = 'F'"
                    + " AND perms = 'org:dealership:info:import'")).isEqualTo(1);

            // 3. 缺失 menu_name_en 回填，既有非空值不被覆盖
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2075"
                    + " AND menu_name_en = 'Organization Management'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2113"
                    + " AND menu_name_en = 'Store Management'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2076"
                    + " AND menu_name_en = 'Store Information Management'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2077"
                    + " AND menu_name_en = 'Dealership Query'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2078"
                    + " AND menu_name_en = 'Dealership Add'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2079"
                    + " AND menu_name_en = 'Custom Dealership Edit'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2080"
                    + " AND menu_name_en = 'Dealership Remove'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2081"
                    + " AND menu_name_en = 'Dealership Export'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2082"
                    + " AND menu_name_en = 'Dealership Import'")).isEqualTo(1);

            // 4. 角色 1/100 获得 9 节点授权，既有授权保留
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (2075,2113,2076,2077,2078,2079,2080,2081,2082)"))
                        .isEqualTo(9);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1"
                    + " AND menu_id = 2099")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100")).isEqualTo(9);

            // 5. 已有页面授权的 role 10 补齐门店管理/组织管理；已有按钮授权的 role 11 补齐目录链路
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (2075,2113,2076)")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10"
                    + " AND menu_id IN (2077,2078,2079,2080,2081,2082)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id IN (2075,2113,2080)")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11"
                    + " AND menu_id = 2076")).isZero();

            // 6. common(2) 未扩权，既有授权保留；无关角色 12 零新增
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id = 2099")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (2075,2113,2076,2077,2078,2079,2080,2081,2082)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12"
                    + " AND menu_id = 2099")).isEqualTo(1);

            // 7. 重复重放 V43 幂等
            int menuCountAfterV43 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV43 = count("SELECT COUNT(*) FROM sys_role_menu");
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV43);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV43);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2076"
                    + " AND menu_name_en = 'Store Information Management'"
                    + " AND component = 'org/dealership/info/index'"
                    + " AND route_name = 'LegacyInfoRoute' AND order_num = 66")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 2079"
                    + " AND menu_name_en = 'Custom Dealership Edit'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1")).isEqualTo(10);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 100")).isEqualTo(9);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 10")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 11")).isEqualTo(3);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 12")).isEqualTo(1);
        } finally {
            dropDatabase();
        }
    }

    private void assertFButton(long parentId, long menuId, String perms,
                               String menuName, String menuNameEn, int orderNum) throws Exception {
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
