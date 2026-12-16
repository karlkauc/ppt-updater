package com.pptupdater.core.config;

/**
 * A data source: a JDBC database or (depending on {@code type}) data that is loaded into an in-memory H2 database
 * for the queries. The password is never in the configuration; it is read at run time from the
 * environment variable {@code passwordEnv} or the password store of the system.
 *
 * @param id                  unique ID that bindings refer to
 * @param description         optional description
 * @param jdbcUrl             e.g. {@code jdbc:postgresql://host:5432/db}
 * @param user                user name, optional
 * @param passwordEnv         name of the environment variable with the password, optional
 * @param queryTimeoutSeconds timeout per query and for connecting; default 60 seconds
 * @param maxRows             maximum number of rows per query; default 100,000
 * @param maxConnections      at most this many connections (and thus concurrent queries) per run; default 4,
 *                            {@code 1} = queries one after the other
 * @param type                kind of source; {@link SourceType#JDBC} if not given
 * @param tables              with {@code inline}: tables with fixed values, one table per name
 * @param file                with {@code excel} and {@code csv}: the file
 * @param rest                with {@code rest}: address, authentication and endpoints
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

    /** JDBC data source. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds, Integer maxRows, Integer maxConnections) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows, maxConnections, null, null,
                null, null);
    }

    /** Data source with fixed values. */
    public static DataSourceConfig inline(String id, String description,
                                          java.util.Map<String, InlineTable> tables) {
        return new DataSourceConfig(id, description, null, null, null, null, null, null, SourceType.INLINE, tables,
                null, null);
    }

    /** Data source from a file ({@link SourceType#EXCEL} or {@link SourceType#CSV}). */
    public static DataSourceConfig file(String id, String description, SourceType type, FileSource file) {
        return new DataSourceConfig(id, description, null, null, null, null, null, null, type, null, file, null);
    }

    /** HTTP interface; user and password variable for authentication. */
    public static DataSourceConfig rest(String id, String description, RestSource rest, String user,
                                        String passwordEnv) {
        return new DataSourceConfig(id, description, null, user, passwordEnv, null, null, null, SourceType.REST, null,
                null, rest);
    }

    public static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 60;

    public static final int DEFAULT_MAX_ROWS = 100_000;

    public static final int DEFAULT_MAX_CONNECTIONS = 4;

    /** Without a number of connections. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds, Integer maxRows) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows, null);
    }

    /** Without an own row limit. */
    public DataSourceConfig(String id, String description, String jdbcUrl, String user, String passwordEnv,
                            Integer queryTimeoutSeconds) {
        this(id, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, null);
    }

    /**
     * Copy in which relative H2 paths ({@code ./…}, {@code ../…}) and relative file paths ({@code file.path}) are
     * resolved against {@code baseDir}.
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
                // stays unchanged; the connector reports the invalid path
            }
        }
        boolean sameUrl = url == null || url.equals(jdbcUrl);
        return sameUrl && resolvedFile == file ? this
                : new DataSourceConfig(id, description, sameUrl ? jdbcUrl : url, user, passwordEnv, queryTimeoutSeconds,
                        maxRows, maxConnections, type, tables, resolvedFile, rest);
    }

    /** Kind of source, {@link SourceType#JDBC} if not given. */
    public SourceType effectiveType() {
        return SourceType.orDefault(type);
    }

    /** Copy with another ID (e.g. to test unsaved input). */
    public DataSourceConfig withId(String newId) {
        return new DataSourceConfig(newId, description, jdbcUrl, user, passwordEnv, queryTimeoutSeconds, maxRows,
                maxConnections, type, tables, file, rest);
    }

    public int effectiveQueryTimeoutSeconds() {
        return queryTimeoutSeconds == null ? DEFAULT_QUERY_TIMEOUT_SECONDS : queryTimeoutSeconds;
    }

    /**
     * Connections that may be open at the same time. In-memory H2 and addresses with {@code INIT} get only one:
     * every further connection would run the init script again or see an empty database of its own. Sources
     * without JDBC as well, so that their data is loaded only once.
     */
    public int effectiveMaxConnections() {
        if (singleConnectionOnly()) {
            return 1;
        }
        return maxConnections == null ? DEFAULT_MAX_CONNECTIONS : Math.max(1, maxConnections);
    }

    /** {@code true} for sources without JDBC, in-memory H2 or with {@code INIT=…} in the address. */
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
