package com.pptupdater.core.library;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;

/**
 * Die Abfrage eines Bindings, wie sie läuft: Datenquelle, SQL und – bei Bibliotheks-Abfragen – die Zuordnung der
 * Parameter.
 *
 * @param source    Datenquelle (aus dem Binding oder {@code @source} der Bibliotheks-Abfrage)
 * @param sql       SQL-Text
 * @param library   Bibliotheks-Abfrage; {@code null} bei {@code query}/{@code queryFile}
 * @param arguments Zuordnung aus dem Binding
 */
public record ResolvedQuery(String source, String sql, LibraryQuery library, Map<String, String> arguments) {

    public ResolvedQuery {
        arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
    }

    /** Abfrage direkt aus dem Binding ({@code query} oder {@code queryFile}). */
    public static ResolvedQuery direct(String source, String sql) {
        return new ResolvedQuery(source, sql, null, null);
    }

    /**
     * Parameter für die Ausführung: ohne Bibliothek die Laufparameter selbst, sonst die zugeordneten Werte.
     *
     * @throws IllegalArgumentException wenn ein Parameter der Bibliotheks-Abfrage keinen Wert hat
     */
    public Map<String, Object> parameters(Map<String, Object> base, LocalDate today) {
        return library == null ? base : QueryArguments.resolve(library, arguments, base, today);
    }

    /** Voll qualifizierte Referenz der Bibliotheks-Abfrage; {@code null} ohne Bibliothek. */
    public String libraryRef() {
        return library == null ? null : library.ref();
    }

    /** SHA-256 des SQL-Texts (belegt im Protokoll, welche Fassung einer Bibliotheks-Abfrage lief). */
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
