package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Optional;

/**
 * Password store of the operating system. On Windows the Credential Manager; there the entries
 * are stored encrypted per Windows user.
 */
public interface SecretStore {

    /** Prefix of the entries, e.g. "PPT Updater/funddata". */
    String PREFIX = "PPT Updater/";

    /** Name of the entry for a data source. */
    static String keyFor(String dataSourceId) {
        return PREFIX + dataSourceId;
    }

    /** true if the store can be used on this system. */
    boolean isAvailable();

    /** Label for messages, e.g. "Windows Credential Manager". */
    String description();

    Optional<String> read(String key) throws SecretStoreException;

    /**
     * @param user optional user name, stored for display only
     */
    void write(String key, String user, String secret) throws SecretStoreException;

    /** Deletes the entry; a missing entry is not an error. */
    void delete(String key) throws SecretStoreException;

    /** Store of this system: the Credential Manager on Windows, none otherwise. */
    static SecretStore system() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        return os.startsWith("windows") ? new WindowsCredentialStore() : unavailable();
    }

    /** No password store (e.g. Linux): reading returns nothing, writing is an error. */
    static SecretStore unavailable() {
        return new SecretStore() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public String description() {
                return tr("kein Passwortspeicher");
            }

            @Override
            public Optional<String> read(String key) {
                return Optional.empty();
            }

            @Override
            public void write(String key, String user, String secret) throws SecretStoreException {
                throw new SecretStoreException(tr("Auf diesem System gibt es keinen unterstützten Passwortspeicher;"
                        + " stattdessen eine Umgebungsvariable verwenden (passwordEnv)"));
            }

            @Override
            public void delete(String key) {
                // nothing to do
            }
        };
    }
}
