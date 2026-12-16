package com.pptupdater.core.library;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;

/**
 * The query of a binding as it runs: data source, SQL and – for library queries – the mapping of the
 * parameters.
 *
 * @param source    data source (from the binding or {@code @source} of the library query)
 * @param sql       SQL text
 * @param library   library query; {@code null} for {@code query}/{@code queryFile}
 * @param arguments mapping from the binding
 */
public record ResolvedQuery(String source, String sql, LibraryQuery library, Map<String, String> arguments) {

    public ResolvedQuery {
        arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
    }

    /** Query directly from the binding ({@code query} or {@code queryFile}). */
    public static ResolvedQuery direct(String source, String sql) {
        return new ResolvedQuery(source, sql, null, null);
    }

    /**
     * Parameters for the execution: without a library the run parameters themselves, otherwise the mapped values.
     *
     * @throws IllegalArgumentException if a parameter of the library query has no value
     */
    public Map<String, Object> parameters(Map<String, Object> base, LocalDate today) {
        return library == null ? base : QueryArguments.resolve(library, arguments, base, today);
    }

    /** Fully qualified reference of the library query; {@code null} without a library. */
    public String libraryRef() {
        return library == null ? null : library.ref();
    }

    /** SHA-256 of the SQL text (documents in the report which version of a library query ran). */
    public String sha256() {
        if (sql == null) {
            return null;
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(sql.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
