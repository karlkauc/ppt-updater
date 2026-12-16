package com.pptupdater.core.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.data.JdbcConnector;
import com.pptupdater.core.data.QueryException;
import java.sql.DriverManager;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PasswordResolverTest {

    private final InMemorySecretStore store = new InMemorySecretStore();

    private static DataSourceConfig ds(String id, String passwordEnv) {
        return new DataSourceConfig(id, null, "jdbc:h2:mem:x", "sa", passwordEnv, null);
    }

    @Test
    void environmentVariableWinsOverStore() throws Exception {
        store.write(SecretStore.keyFor("db"), "sa", "aus-speicher");
        var resolver = new PasswordResolver(Map.of("PW", "aus-umgebung")::get, store);
        assertThat(resolver.password(ds("db", "PW"))).contains("aus-umgebung");
        assertThat(resolver.password(ds("db", null))).contains("aus-speicher");
    }

    @Test
    void missingEnvironmentVariableIsAnError() {
        var resolver = new PasswordResolver(name -> null, store);
        assertThatThrownBy(() -> resolver.password(ds("db", "FEHLT")))
                .isInstanceOf(QueryException.class)
                .hasMessage("Umgebungsvariable FEHLT mit dem Passwort für Datenquelle 'db' ist nicht gesetzt");
    }

    @Test
    void noPasswordWhenNothingIsConfigured() throws Exception {
        assertThat(new PasswordResolver(name -> null, store).password(ds("db", null))).isEmpty();
        assertThat(PasswordResolver.environmentOnly(name -> null).password(ds("db", null))).isEmpty();
    }

    @Test
    void storeErrorsBecomeQueryExceptions() {
        SecretStore broken = new SecretStore() {
            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public String description() {
                return "kaputt";
            }

            @Override
            public Optional<String> read(String key) throws SecretStoreException {
                throw new SecretStoreException("gesperrt");
            }

            @Override
            public void write(String key, String user, String secret) {
            }

            @Override
            public void delete(String key) {
            }
        };
        assertThatThrownBy(() -> new PasswordResolver(name -> null, broken).password(ds("db", null)))
                .hasMessage("Passwort für Datenquelle 'db' nicht lesbar: gesperrt");
    }

    @Test
    void unavailableStoreRefusesToWrite() {
        assertThatThrownBy(() -> SecretStore.unavailable().write("k", null, "s"))
                .isInstanceOf(SecretStoreException.class)
                .hasMessageContaining("Umgebungsvariable");
    }

    @Test
    void connectorUsesStoredPassword() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (var setup = DriverManager.getConnection(url, "sa", "geheim")) {
            assertThat(setup.isValid(1)).isTrue();
            store.write(SecretStore.keyFor("db"), "sa", "geheim");
            var config = new DataSourceConfig("db", null, url, "sa", null, null);
            try (var connector = new JdbcConnector(config, new PasswordResolver(name -> null, store))) {
                assertThat(connector.testConnection()).startsWith("H2");
            }
            store.delete(SecretStore.keyFor("db"));
            try (var connector = new JdbcConnector(config, new PasswordResolver(name -> null, store))) {
                assertThatThrownBy(connector::testConnection).hasMessageContaining("fehlgeschlagen");
            }
        }
    }
}
