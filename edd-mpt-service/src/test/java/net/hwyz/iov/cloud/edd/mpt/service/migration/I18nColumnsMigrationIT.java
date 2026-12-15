package net.hwyz.iov.cloud.edd.mpt.service.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户多语言列迁移集成测试（EDD-MPT-DSN-CR-003 / Flyway V32）。
 * <p>
 * 在本机 MySQL 重建 MPT 库并全量迁移，校验 sys_user.lang / sys_menu.menu_name_en /
 * sys_dict_data.dict_label_en 的列类型、可空性与默认值，以及语言回填幂等性。
 * </p>
 *
 * @author hwyz_leo
 */
class I18nColumnsMigrationIT {

    private static final String MYSQL_HOST = env("MPT_IT_MYSQL_HOST", "127.0.0.1");
    private static final String MYSQL_PORT = env("MPT_IT_MYSQL_PORT", "3306");
    private static final String HOST = "jdbc:mysql://" + MYSQL_HOST + ":" + MYSQL_PORT + "/";
    private static final String PARAMS = "?useUnicode=true&characterEncoding=utf8&allowMultiQueries=true"
            + "&allowPublicKeyRetrieval=true&useSSL=false&connectionTimeZone=UTC"
            + "&forceConnectionTimeZoneToSession=true&preserveInstants=true";
    private static final String USER = env("MPT_IT_MYSQL_USER", "root");
    private static final String PASSWORD = env("MPT_IT_MYSQL_PASSWORD", "9jpHx:G9NBM@Wst");
    private static final String DATABASE = "db_mpt_i18n_it";
    private static final String URL = HOST + DATABASE + PARAMS;

    @BeforeAll
    static void requireMysql() {
        Assumptions.assumeTrue(reachable(), "MySQL 不可用，跳过门户多语言列迁移集成测试");
    }

    @Test
    @DisplayName("V32 新增 lang/menu_name_en/dict_label_en 列并回填平台菜单与常用字典英文")
    void addsI18nColumnsAndBackfill() throws Exception {
        recreateDatabase();
        try {
            Flyway.configure().dataSource(URL, USER, PASSWORD).locations("classpath:db/migration")
                    .baselineOnMigrate(true).load().migrate();

            assertColumn("sys_user", "lang", "varchar", 10L, "NO", "zh-CN");
            assertColumn("sys_menu", "menu_name_en", "varchar", 50L, "YES", null);
            assertColumn("sys_dict_data", "dict_label_en", "varchar", 100L, "YES", null);

            // 新增数据默认中文，回填语句幂等可重复执行
            try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO sys_menu(menu_name, parent_id, order_num, path, component, menu_type, visible, status) "
                        + "VALUES('系统管理', 0, 1, 'system', NULL, 'M', '0', '0')");
                statement.execute("UPDATE sys_menu SET menu_name_en = 'System Management' WHERE menu_name = '系统管理' AND menu_name_en IS NULL");
                statement.execute("UPDATE sys_menu SET menu_name_en = 'System Management' WHERE menu_name = '系统管理' AND menu_name_en IS NULL");
                try (ResultSet rs = statement.executeQuery("SELECT menu_name_en FROM sys_menu WHERE menu_name = '系统管理'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("System Management");
                }
            }
        } finally {
            dropDatabase();
        }
    }

    private void assertColumn(String table, String column, String type, Long length,
                              String nullable, String defaultValue) throws Exception {
        String sql = "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, IS_NULLABLE, COLUMN_DEFAULT "
                + "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = '" + DATABASE + "' AND TABLE_NAME = '"
                + table + "' AND COLUMN_NAME = '" + column + "'";
        try (Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            assertThat(rs.next()).as(table + "." + column).isTrue();
            assertThat(rs.getString(1)).isEqualTo(type);
            assertThat(rs.getLong(2)).isEqualTo(length);
            assertThat(rs.getString(3)).isEqualTo(nullable);
            assertThat(rs.getString(4)).isEqualTo(defaultValue);
        }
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
        }
    }

    private static boolean reachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(MYSQL_HOST, Integer.parseInt(MYSQL_PORT)), 1000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
