package com.pptupdater.core.config;

/**
 * Eine Datenquelle: eine JDBC-Datenbank oder (je nach {@code type}) Daten, die für die Abfragen in eine H2-Datenbank
 * im Speicher geladen werden. Das Passwort steht nie in der Konfiguration, sondern wird zur Laufzeit aus der
 * Umgebungsvariable {@code passwordEnv} oder dem Passwortspeicher des Systems gelesen.
 *
 * @param id                  eindeutige ID, auf die Bindings verweisen
 * @param description         optionale Beschreibung
 * @param jdbcUrl             z. B. {@code jdbc:postgresql://host:5432/db}
 * @param user                Benutzername, optional
 * @param passwordEnv         Name der Umgebungsvariable mit dem Passwort, optional
 * @param queryTimeoutSeconds Timeout pro Abfrage und für den Verbindungsaufbau; Standard 60 Sekunden
 * @param maxRows             Höchstzahl Zeilen je Abfrage; Standard 100.000
 * @param maxConnections      höchstens so viele Verbindungen (und damit gleichzeitige Abfragen) je Lauf; Standard 4,
 *                            {@code 1} = Abfragen nacheinander
 * @param type                Art der Quelle; ohne Angabe {@link SourceType#JDBC}
 * @param tables              bei {@code inline}: Tabellen mit festen Werten, je Name eine Tabelle
 * @param file                bei {@code excel} und {@code csv}: die Datei
 * @param rest                bei {@code rest}: Adresse, Anmeldung und Endpunkte
 */
@com.fasterxml.jackson.annotation.JsonPropertyOrder({"id", "description", "type"})
public record DataSourceConfig(
        String id,
        String description,
        String jdbcUrl,
        String user,
        String passwordEnv,
        Integer queryTimeoutSeconds,
        Integer maxRows,
        Integer maxConnections,
        SourceType type,
        java.util.Map<String, InlineTable> tables,
        FileSource file,
        RestSource rest) {

    public DataSourceConfig {
        tables = tables == null ? java.util.Map.of() : java.util.Collections.unmodifiableMap(
                new java.util.LinkedHashMap<>(tables));
    }

    /** JDBC-Datenquelle. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds, Integer maxRows, Integer maxConnections) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows, maxConnections, null, null,
                null, null);
    }

    /** Datenquelle mit festen Werten. */
    public static DataSourceConfig inline(String id, String description,
                                          java.util.Map<String, InlineTable> tables) {
        return new DataSourceConfig(id, description, null, null, null, null, null, null, SourceType.INLINE, tables,
                null, null);
    }

    /** Datenquelle aus einer Datei ({@link SourceType#EXCEL} oder {@link SourceType#CSV}). */
    public static DataSourceConfig file(String id, String description, SourceType type, FileSource file) {
        return new DataSourceConfig(id, description, null, null, null, null, null, null, type, null, file, null);
    }

    /** HTTP-Schnittstelle; Benutzer und Passwort-Variable für die Anmeldung. */
    public static DataSourceConfig rest(String id, String description, RestSource rest, String user,
                                        String passwordEnv) {
        return new DataSourceConfig(id, description, null, user, passwordEnv, null, null, null, SourceType.REST, null,
                null, rest);
    }

    public static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 60;

    public static final int DEFAULT_MAX_ROWS = 100_000;

    public static final int DEFAULT_MAX_CONNECTIONS = 4;

    /** Ohne Angabe der Verbindungszahl. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds, Integer maxRows) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows, null);
    }

    /** Ohne eigene Zeilengrenze. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, null);
    }

    /**
     * Kopie, in der relative H2-Pfade ({@code ./…}, {@code ../…}) und relative Dateipfade ({@code file.path}) gegen
     * {@code baseDir} aufgelöst sind.
     */
    public DataSourceConfig resolvedAgainst(java.nio.file.Path baseDir) {
        String url = JdbcUrls.resolveRelativeH2(jdbcUrl, baseDir);
        FileSource resolvedFile = file;
        if (file != null && file.path() != null && baseDir != null && !file.path().isBlank()) {
            try {
                java.nio.file.Path p = java.nio.file.Path.of(file.path());
                if (!p.isAbsolute()) {
                    resolvedFile = file.withPath(baseDir.resolve(p).normalize().toString());
                }
            } catch (java.nio.file.InvalidPathException e) {
                // bleibt unverändert; der Connector meldet den ungültigen Pfad
            }
        }
        boolean sameUrl = url == null || url.equals(jdbcUrl);
        return sameUrl && resolvedFile == file ? this
                : new DataSourceConfig(id, description, sameUrl ? jdbcUrl : url, user, passwordEnv, queryTimeoutSeconds,
                        maxRows, maxConnections, type, tables, resolvedFile, rest);
    }

    /** Art der Quelle, {@link SourceType#JDBC} ohne Angabe. */
    public SourceType effectiveType() {
        return SourceType.orDefault(type);
    }

    /** Kopie mit anderer ID (z. B. zum Testen ungespeicherter Eingaben). */
    public DataSourceConfig withId(String newId) {
        return new DataSourceConfig(newId, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows,
                maxConnections, type, tables, file, rest);
    }

    public int effectiveQueryTimeoutSeconds() {
        return queryTimeoutSeconds == null ? DEFAULT_QUERY_TIMEOUT_SECONDS : queryTimeoutSeconds;
    }

    /**
     * Verbindungen, die gleichzeitig offen sein dürfen. H2 im Speicher und Adressen mit {@code INIT} bekommen nur eine:
     * Jede weitere Verbindung würde das Init-Skript erneut ausführen bzw. eine eigene leere Datenbank sehen. Quellen
     * ohne JDBC ebenfalls, damit ihre Daten nur einmal geladen werden.
     */
    public int effectiveMaxConnections() {
        if (singleConnectionOnly()) {
            return 1;
        }
        return maxConnections == null ? DEFAULT_MAX_CONNECTIONS : Math.max(1, maxConnections);
    }

    /** {@code true} bei Quellen ohne JDBC, H2 im Speicher oder mit {@code INIT=…} in der Adresse. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean singleConnectionOnly() {
        if (effectiveType() != SourceType.JDBC) {
            return true;
        }
        String url = jdbcUrl == null ? "" : jdbcUrl.toLowerCase(java.util.Locale.ROOT);
        return url.startsWith("jdbc:h2:mem:") || url.contains(";init=");
    }

    public int effectiveMaxRows() {
        return maxRows == null ? DEFAULT_MAX_ROWS : maxRows;
    }
}
