package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.data.QueryException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Determines the password of a data source:
 * <ol>
 *   <li>if {@code passwordEnv} is given, from this environment variable (if it is missing, that is an error),</li>
 *   <li>otherwise from the password store of the system under "PPT Updater/&lt;id&gt;",</li>
 *   <li>otherwise without a password (e.g. Windows authentication or demo).</li>
 * </ol>
 */
public final class PasswordResolver {

    private final Function<String, String> environment;
    private final SecretStore store;

    public PasswordResolver(Function<String, String> environment, SecretStore store) {
        this.environment = Objects.requireNonNull(environment);
        this.store = Objects.requireNonNull(store);
    }

    /** Environment variables of the process and the password store of this system. */
    public static PasswordResolver system() {
        return new PasswordResolver(System::getenv, SecretStore.system());
    }

    /** Environment variables only, no password store. */
    public static PasswordResolver environmentOnly(Function<String, String> environment) {
        return new PasswordResolver(environment, SecretStore.unavailable());
    }

    public SecretStore store() {
        return store;
    }

    public Function<String, String> environment() {
        return environment;
    }

    public Optional<String> password(DataSourceConfig config) throws QueryException {
        if (config.passwordEnv() != null) {
            String value = environment.apply(config.passwordEnv());
            if (value == null) {
                throw new QueryException(tr("Umgebungsvariable %s mit dem Passwort für Datenquelle '%s' ist nicht"
                        + " gesetzt", config.passwordEnv(), config.id()));
            }
            return Optional.of(value);
        }
        if (config.id() == null) {
            return Optional.empty();
        }
        try {
            return store.read(SecretStore.keyFor(config.id()));
        } catch (SecretStoreException e) {
            throw new QueryException(tr("Passwort für Datenquelle '%s' nicht lesbar: %s", config.id(), e.getMessage()),
                    e);
        }
    }
}
