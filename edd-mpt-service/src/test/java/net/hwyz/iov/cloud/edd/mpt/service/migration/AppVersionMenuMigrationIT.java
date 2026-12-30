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
 * 营销管理 / App运营 / App版本管理菜单权限迁移集成测试（V45，
 * EDD-MPT-REQ/DSN-CR-013，UFR-12-016）。
 * <p>
 * 场景 A（空基线）：Flyway 迁移至 V44（V45 前置链）并预置角色 1/2/100，断言无
 * mkt:cms:appVersion:* 节点与权限码；执行 V45 后新增 1 页面 + 6 按钮（共 7 节点），
 * 权限码恰为 7 条（list + query/add/edit/publish/disable/history），页面与按钮字段、
 * 父级、顺序、中英文名正确，角色 1/100 各获 7 节点 + App运营 + 营销管理共 9 节点授权，
 * common(2) 零新增；既有 V38/V39/V44 菜单权限不变；重放 V45 两次幂等；脚本纯 DML 无 DDL。
 * <p>
 * 场景 B（App运营缺失补建）：删除 V44 基线中的 App运营目录后执行 V45，验证在营销管理下
 * 补建 App运营（menu_name_en=App Operation、order_num=2、icon=guide），并在其下创建 7 节点
 * 与授权，重复执行不产生重复目录/节点/授权。
 * <p>
 * 场景 C（预置已存在节点 + 防御修正）：预置已存在的 App版本管理页面与 6 按钮（含缺省/空/
 * 既有非空英文名、异形字段）以及父级错位的 App运营，执行 V45 后仅空值回填英文名、不覆盖
 * 既有字段、不重复创建、修正 App运营 parent_id；角色 1/100 获 9 节点，common(2) 与既有
 * 页面/按钮授权角色均不被扩权或回收；重放幂等。
 * <p>
 * 场景 D（父级缺失安全跳过）：删除营销管理目录后执行 V45，验证不创建 App版本管理/按钮、
 * 不产生任何授权，且已存在 App运营节点仍按空值规则回填英文名。
 *
 * @author hwyz_leo
 */
class AppVersionMenuMigrationIT {

    private static final String MYSQL_HOST = env("MPT_APP_VERSION_IT_MYSQL_HOST", "127.0.0.1");

    private static final String MYSQL_PORT = env("MPT_APP_VERSION_IT_MYSQL_PORT", "3306");

    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";

    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";

    private static final String USER = "root";

    private static final String PASSWORD = "9jpHx:G9NBM@Wst";

    private static final String DATABASE = "db_mpt_app_version_menu_it";

    private static final String URL = HOST + DATABASE + PARAMS;

    private static final String MIGRATION_SQL = "/db/migration/V45__mkt_cms_app_version_menu_permissions.sql";

    private static final String ALL_PERMS = "'mkt:cms:appVersion:list',"
            + "'mkt:cms:appVersion:query','mkt:cms:appVersion:add',"
            + "'mkt:cms:appVersion:edit','mkt:cms:appVersion:publish',"
            + "'mkt:cms:appVersion:disable','mkt:cms:appVersion:history'";

    private static final String BUTTON_PERMS = "'mkt:cms:appVersion:query',"
            + "'mkt:cms:appVersion:add','mkt:cms:appVersion:edit',"
            + "'mkt:cms:appVersion:publish','mkt:cms:appVersion:disable',"
            + "'mkt:cms:appVersion:history'";

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过 App 版本管理菜单迁移集成测试");
    }

    @Test
    @DisplayName("V45 空基线：新增 1 页面 + 6 按钮与 7 条权限码，授权 1/100 且可重复执行")
    void migrateFromEmptyBaseline() throws Exception {
        recreateDatabase();
        try {
            migrateTo("44");
            seedRoles(1, 2, 100);

            long marketingId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing' ORDER BY menu_id LIMIT 1");
            long appOperationId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1");
            long exploreId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE perms = 'mkt:cms:explore:query' AND menu_type = 'C'");
            long serviceId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE perms = 'mkt:cms:service:query' AND menu_type = 'C'");
            long afsId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'afs' AND menu_type = 'M'");

            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'appVersion'")).isZero();
            int explorePermsBefore = count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:explore:%'");
            int servicePermsBefore = count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'");
            int afsPermsBefore = count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'");
            assertThat(servicePermsBefore).isEqualTo(5);
            assertThat(afsPermsBefore).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + exploreId
                    + " AND parent_id = " + appOperationId + " AND order_num = 1")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + appOperationId + " AND order_num = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + afsId
                    + " AND menu_name = '售后服务'")).isEqualTo(1);
            // V33 已回填既有 App运营英文名，V45 不覆盖既有非空值
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND menu_name_en = 'App Operations'")).isEqualTo(1);

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("45");

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 7);
            long appVersionRoot = assertAppVersionMenuCreated(appOperationId);

            // 权限码恰为 7 条（页面 list + 6 按钮）
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isEqualTo(7);
            assertThat(count("SELECT COUNT(DISTINCT perms) FROM sys_menu"
                    + " WHERE perms LIKE 'mkt:cms:appVersion:%'")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms IN (" + ALL_PERMS + ")"))
                    .isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'C'"
                    + " AND perms = 'mkt:cms:appVersion:list'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms IN (" + BUTTON_PERMS + ")")).isEqualTo(6);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_type = 'F'"
                    + " AND perms = 'mkt:cms:appVersion:list'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + appVersionRoot
                    + " AND menu_type = 'F'")).isEqualTo(6);

            // 角色 1/100 各获 9 节点（7 节点 + App运营 + 营销管理），common(2) 零新增
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(9);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingId + "," + appOperationId + ")")).isEqualTo(2);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.perms LIKE 'mkt:cms:appVersion:%' OR m.menu_id = " + appVersionRoot
                        + ")")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore + 18);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            // 既有 V38/V39/V44 菜单/权限不受影响
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing' ORDER BY menu_id LIMIT 1"))
                    .isEqualTo(marketingId);
            assertThat(scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1"))
                    .isEqualTo(appOperationId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:service:%'"))
                    .isEqualTo(servicePermsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:explore:%'"))
                    .isEqualTo(explorePermsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'afs:%'"))
                    .isEqualTo(afsPermsBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + exploreId
                    + " AND parent_id = " + appOperationId + " AND order_num = 1")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + serviceId
                    + " AND parent_id = " + appOperationId + " AND order_num = 2")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + afsId
                    + " AND menu_name = '售后服务'")).isEqualTo(1);

            // 纯 DML 无 DDL
            String migrationSql = readMigrationSql();
            String dmlOnly = stripComments(migrationSql).toUpperCase();
            assertThat(dmlOnly).doesNotContain("ALTER TABLE", "CREATE TABLE", "DROP TABLE", "DROP DATABASE",
                    "TRUNCATE", "DELETE FROM", "CREATE INDEX", "ALTER DATABASE");

            // 幂等：连续重放 V45 两次无重复节点/授权
            int menuCountAfterV45 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV45 = count("SELECT COUNT(*) FROM sys_role_menu");
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV45);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV45);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'appVersion'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isEqualTo(7);
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu rm"
                        + " INNER JOIN sys_menu m ON m.menu_id = rm.menu_id"
                        + " WHERE rm.role_id = " + roleId
                        + " AND (m.perms LIKE 'mkt:cms:appVersion:%' OR m.menu_id = " + appVersionRoot
                        + ")")).isEqualTo(7);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            migrateTo("45");
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV45);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV45);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V45 App运营缺失：在营销管理下补建 App运营并创建 7 节点与授权，可重复执行")
    void recreateAppOperationWhenMissing() throws Exception {
        recreateDatabase();
        try {
            migrateTo("44");
            seedRoles(1, 2, 100);

            long marketingId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing' ORDER BY menu_id LIMIT 1");
            long oldAppOperationId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1");
            executeSql("DELETE FROM sys_menu WHERE menu_id = " + oldAppOperationId
                    + " AND path = 'app-operation' AND menu_type = 'M'");

            assertThat(count("SELECT COUNT(*) FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M'")).isZero();

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            migrateTo("45");

            long appOperationId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1");
            assertThat(appOperationId).isNotEqualTo(oldAppOperationId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND menu_name = 'App运营' AND menu_name_en = 'App Operation'"
                    + " AND parent_id = " + marketingId + " AND order_num = 2"
                    + " AND path = 'app-operation' AND component IS NULL AND query IS NULL"
                    + " AND route_name = '' AND is_frame = 1 AND is_cache = 0"
                    + " AND menu_type = 'M' AND visible = '0' AND status = '0'"
                    + " AND perms = '' AND icon = 'guide' AND create_by = 'admin'")).isEqualTo(1);

            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore + 8);
            long appVersionRoot = assertAppVersionMenuCreated(appOperationId);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isEqualTo(7);

            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingId + "," + appOperationId
                        + "," + appVersionRoot + ")")).isEqualTo(3);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(9);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();

            int menuCountAfter = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfter = count("SELECT COUNT(*) FROM sys_role_menu");
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfter);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'app-operation'"
                    + " AND menu_type = 'M'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isEqualTo(7);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V45 已存在节点：仅空值回填英文、不重复创建/覆盖字段，角色 1/100 兜底且不扩权其他角色")
    void migrateWithExistingAppVersionNodes() throws Exception {
        recreateDatabase();
        try {
            migrateTo("44");
            seedRoles(1, 2, 100, 3);

            long marketingId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing' ORDER BY menu_id LIMIT 1");
            long appOperationId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1");

            // 父级错位（历史异常），V45 防御性修正为营销管理
            executeSql("UPDATE sys_menu SET parent_id = 0 WHERE menu_id = " + appOperationId);
            // 预置已存在的 App版本管理节点（含缺省/空/既有非空英文名与异形字段）
            insertMenu(4001L, "App版本管理", null, appOperationId, 99, "appVersion",
                    "legacy/appVersion/index", "legacy=1", "LegacyAppVersion", "C",
                    "mkt:cms:appVersion:list", "legacy-version-icon");
            insertMenu(4002L, "版本查询", "", 4001L, 11, "",
                    null, null, "", "F", "mkt:cms:appVersion:query", "#");
            insertMenu(4003L, "版本新增", null, 4001L, 12, "",
                    null, null, "", "F", "mkt:cms:appVersion:add", "#");
            insertMenu(4004L, "版本修改", "Custom Edit", 4001L, 13, "",
                    null, null, "", "F", "mkt:cms:appVersion:edit", "legacy-edit-icon");
            insertMenu(4005L, "版本发布", "", 4001L, 14, "",
                    null, null, "", "F", "mkt:cms:appVersion:publish", "#");
            insertMenu(4006L, "版本停用", null, 4001L, 15, "",
                    null, null, "", "F", "mkt:cms:appVersion:disable", "#");
            insertMenu(4007L, "操作记录", null, 4001L, 16, "",
                    null, null, "", "F", "mkt:cms:appVersion:history", "#");

            // common(2) 预置营销管理+App运营既有授权；role 3 仅有历史页面与查询按钮授权
            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + marketingId + ")");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, " + appOperationId + ")");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (3, 4001)");
                statement.execute("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (3, 4002)");
            }

            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("45");

            // 1. 不重复创建节点，节点数与 ID 不变
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id IN"
                    + " (4001,4002,4003,4004,4005,4006,4007)")).isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'appVersion'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isEqualTo(7);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = 4001"
                    + " AND menu_type = 'F'")).isEqualTo(6);

            // 2. App运营父级被修正为营销管理，既有英文名不覆盖
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND parent_id = " + marketingId + " AND update_by = 'admin'"
                    + " AND update_time IS NOT NULL")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND menu_name_en = 'App Operations'")).isEqualTo(1);

            // 3. 仅空值回填 menu_name_en，既有非空值与既有字段不被修改
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4001"
                    + " AND menu_name = 'App版本管理' AND menu_name_en = 'App Version Management'"
                    + " AND parent_id = " + appOperationId + " AND order_num = 99"
                    + " AND path = 'appVersion' AND component = 'legacy/appVersion/index'"
                    + " AND query = 'legacy=1' AND route_name = 'LegacyAppVersion'"
                    + " AND is_frame = 1 AND is_cache = 0 AND menu_type = 'C'"
                    + " AND visible = '0' AND status = '0'"
                    + " AND perms = 'mkt:cms:appVersion:list'"
                    + " AND icon = 'legacy-version-icon'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4002"
                    + " AND parent_id = 4001 AND order_num = 11"
                    + " AND menu_name_en = 'App Version Query'"
                    + " AND perms = 'mkt:cms:appVersion:query'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4003"
                    + " AND parent_id = 4001 AND order_num = 12"
                    + " AND menu_name_en = 'App Version Add'"
                    + " AND perms = 'mkt:cms:appVersion:add'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4004"
                    + " AND parent_id = 4001 AND order_num = 13"
                    + " AND menu_name_en = 'Custom Edit'"
                    + " AND icon = 'legacy-edit-icon'"
                    + " AND perms = 'mkt:cms:appVersion:edit'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4005"
                    + " AND parent_id = 4001 AND order_num = 14"
                    + " AND menu_name_en = 'App Version Publish'"
                    + " AND perms = 'mkt:cms:appVersion:publish'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4006"
                    + " AND parent_id = 4001 AND order_num = 15"
                    + " AND menu_name_en = 'App Version Disable'"
                    + " AND perms = 'mkt:cms:appVersion:disable'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4007"
                    + " AND parent_id = 4001 AND order_num = 16"
                    + " AND menu_name_en = 'App Version Operation History'"
                    + " AND perms = 'mkt:cms:appVersion:history'")).isEqualTo(1);

            // 4. 授权：role 1/100 各获 9 节点；role 2/3 保持既有授权，不扩权、不回收
            for (long roleId : new long[]{1L, 100L}) {
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId
                        + " AND menu_id IN (" + marketingId + "," + appOperationId
                        + ",4001,4002,4003,4004,4005,4006,4007)")).isEqualTo(9);
                assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = " + roleId))
                        .isEqualTo(9);
            }
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2"
                    + " AND menu_id IN (4001,4002,4003,4004,4005,4006,4007)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (4001,4002)")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3"
                    + " AND menu_id IN (" + marketingId + "," + appOperationId
                    + ",4003,4004,4005,4006,4007)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore + 18);

            // 5. 重放幂等：节点/授权数与回填结果稳定
            int menuCountAfterV45 = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountAfterV45 = count("SELECT COUNT(*) FROM sys_role_menu");
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountAfterV45);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountAfterV45);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4001"
                    + " AND menu_name_en = 'App Version Management'"
                    + " AND component = 'legacy/appVersion/index' AND order_num = 99")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = 4004"
                    + " AND menu_name_en = 'Custom Edit'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 3")).isEqualTo(2);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isEqualTo(2);
        } finally {
            dropDatabase();
        }
    }

    @Test
    @DisplayName("V45 父级缺失：营销管理不存在时跳过节点创建与授权，仅对已存在节点回填空值英文名")
    void skipWhenParentMissing() throws Exception {
        recreateDatabase();
        try {
            migrateTo("44");
            seedRoles(1, 2, 100);

            long marketingId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing' ORDER BY menu_id LIMIT 1");
            long appOperationId = scalar("SELECT menu_id FROM sys_menu"
                    + " WHERE path = 'app-operation' AND menu_type = 'M' ORDER BY menu_id LIMIT 1");
            executeSql("DELETE FROM sys_menu WHERE menu_id = " + marketingId
                    + " AND parent_id = 0 AND path = 'marketing'");
            executeSql("UPDATE sys_menu SET menu_name_en = NULL WHERE menu_id = " + appOperationId);

            assertThat(count("SELECT COUNT(*) FROM sys_menu"
                    + " WHERE parent_id = 0 AND path = 'marketing'")).isZero();
            int menuCountBefore = count("SELECT COUNT(*) FROM sys_menu");
            int roleMenuCountBefore = count("SELECT COUNT(*) FROM sys_role_menu");

            migrateTo("45");

            // 不创建 App版本管理页面/按钮，不产生任何授权
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE path = 'appVersion'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'mkt:cms:appVersion:%'"))
                    .isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id IN (1, 100)")).isZero();
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 2")).isZero();
            // 已存在节点仍按空值规则回填英文名，不改父级为 NULL
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND menu_name_en = 'App Operation'")).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appOperationId
                    + " AND parent_id = " + marketingId)).isEqualTo(1);

            // 重放幂等
            String migrationSql = readMigrationSql();
            executeSqlScript(migrationSql);
            assertThat(count("SELECT COUNT(*) FROM sys_menu")).isEqualTo(menuCountBefore);
            assertThat(count("SELECT COUNT(*) FROM sys_role_menu")).isEqualTo(roleMenuCountBefore);
        } finally {
            dropDatabase();
        }
    }

    /**
     * 校验 V45 空基线/补建 App运营场景下新建的 App版本管理节点结构，并返回页面 menu_id。
     */
    private long assertAppVersionMenuCreated(long appOperationId) throws Exception {
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE parent_id = " + appOperationId
                + " AND path = 'appVersion' AND menu_type = 'C'")).isEqualTo(1);
        long appVersionPage = scalar("SELECT menu_id FROM sys_menu"
                + " WHERE parent_id = " + appOperationId + " AND path = 'appVersion' AND menu_type = 'C'");
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE menu_id = " + appVersionPage
                + " AND menu_name = 'App版本管理' AND menu_name_en = 'App Version Management'"
                + " AND parent_id = " + appOperationId + " AND order_num = 3"
                + " AND path = 'appVersion' AND component = 'cms/appVersion/index'"
                + " AND query IS NULL AND route_name = ''"
                + " AND is_frame = 1 AND is_cache = 0"
                + " AND menu_type = 'C' AND visible = '0' AND status = '0'"
                + " AND perms = 'mkt:cms:appVersion:list' AND icon = 'smartphone'"
                + " AND create_by = 'admin'")).isEqualTo(1);

        assertFButton(appVersionPage, "mkt:cms:appVersion:query",
                "版本查询", "App Version Query", 1);
        assertFButton(appVersionPage, "mkt:cms:appVersion:add",
                "版本新增", "App Version Add", 2);
        assertFButton(appVersionPage, "mkt:cms:appVersion:edit",
                "版本修改", "App Version Edit", 3);
        assertFButton(appVersionPage, "mkt:cms:appVersion:publish",
                "版本发布", "App Version Publish", 4);
        assertFButton(appVersionPage, "mkt:cms:appVersion:disable",
                "版本停用", "App Version Disable", 5);
        assertFButton(appVersionPage, "mkt:cms:appVersion:history",
                "操作记录", "App Version Operation History", 6);
        return appVersionPage;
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

    private void executeSql(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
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
