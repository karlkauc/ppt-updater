package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Treiber, die keine schreibgeschützte Verbindung kennen (wie DuckDB), bleiben nutzbar. */
class ReadOnlyUnsupportedTest {

    /** Leitet {@code jdbc:ohnereadonly:} an H2 im Speicher weiter; {@code setReadOnly} schlägt fehl wie bei DuckDB. */
    static final class NoReadOnlyDriver implements Driver {
        private static final String PREFIX = "jdbc:ohnereadonly:";

        @Override
        public Connection connect(String url, Properties info) throws SQLException {
            if (!acceptsURL(url)) {
                return null;
            }
            Connection h2 = DriverManager.getConnection("jdbc:h2:mem:" + url.substring(PREFIX.length())
                    + ";DB_CLOSE_DELAY=-1");
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        if (method.getName().equals("setReadOnly")) {
                            throw new SQLException("Can't change read-only status on connection level.");
                        }
                        try {
                            return method.invoke(h2, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }

        @Override
        public boolean acceptsURL(String url) {
            return url != null && url.startsWith(PREFIX);
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }
    }

    private static final NoReadOnlyDriver DRIVER = new NoReadOnlyDriver();

    @BeforeAll
    static void register() throws SQLException {
        DriverManager.registerDriver(DRIVER);
    }

    @AfterAll
    static void deregister() throws SQLException {
        DriverManager.deregisterDriver(DRIVER);
    }

    @Test
    void queriesWorkAndWritingStaysBlocked() throws Exception {
        String url = "jdbc:ohnereadonly:" + UUID.randomUUID();
        try (Connection setup = DRIVER.connect(url, new Properties()); var st = setup.createStatement()) {
            st.execute("CREATE TABLE t (n INT)");
            st.execute("INSERT INTO t VALUES (1), (2)");
        }
        DataSourceConfig ds = new DataSourceConfig("x", null, url, null, null, null);
        try (JdbcConnector c = new JdbcConnector(ds, name -> null)) {
            assertThat(c.testConnection()).startsWith("H2");
            assertThat(c.query("SELECT n FROM t ORDER BY n", Map.of()).rows()).containsExactly(List.of(1), List.of(2));
            assertThatThrownBy(() -> c.query("DELETE FROM t", Map.of())).isInstanceOf(QueryException.class);
        }
    }
}
