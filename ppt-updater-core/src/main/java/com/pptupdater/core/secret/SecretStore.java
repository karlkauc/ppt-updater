package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Optional;

/**
 * Passwortspeicher des Betriebssystems. Unter Windows die Anmeldeinformationsverwaltung
 * (Credential Manager); dort sind die Einträge pro Windows-Benutzer verschlüsselt abgelegt.
 */
public interface SecretStore {

    /** Präfix der Einträge, z. B. „PPT Updater/fondsdaten“. */
    String PREFIX = "PPT Updater/";

    /** Name des Eintrags für eine Datenquelle. */
    static String keyFor(String dataSourceId) {
        return PREFIX + dataSourceId;
    }

    /** true, wenn der Speicher auf diesem System nutzbar ist. */
    boolean isAvailable();

    /** Bezeichnung für Meldungen, z. B. „Windows-Anmeldeinformationsverwaltung“. */
    String description();

    Optional<String> read(String key) throws SecretStoreException;

    /**
     * @param user optionaler Benutzername, wird nur zur Anzeige mitgespeichert
     */
    void write(String key, String user, String secret) throws SecretStoreException;

    /** Löscht den Eintrag; ein fehlender Eintrag ist kein Fehler. */
    void delete(String key) throws SecretStoreException;

    /** Speicher dieses Systems: unter Windows die Anmeldeinformationsverwaltung, sonst keiner. */
    static SecretStore system() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        return os.startsWith("windows") ? new WindowsCredentialStore() : unavailable();
    }

    /** Kein Passwortspeicher (z. B. Linux): Lesen liefert nichts, Schreiben ist ein Fehler. */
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
                // nichts zu tun
            }
        };
    }
}
