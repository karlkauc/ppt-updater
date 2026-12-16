package com.pptupdater.core.sql;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * SQL mit benannten Parametern ({@code :name}), übersetzt in JDBC-Platzhalter ({@code ?}).
 *
 * <p>Parameter in String-Literalen, Bezeichnern in doppelten Anführungszeichen und
 * Kommentaren werden ignoriert, ebenso PostgreSQL-Casts wie {@code ::date}.
 *
 * @param originalSql    die Abfrage wie konfiguriert
 * @param jdbcSql        die Abfrage mit {@code ?} statt {@code :name}
 * @param parameterOrder Parameternamen in der Reihenfolge der Platzhalter (mit Wiederholungen)
 */
public record NamedParameterSql(String originalSql, String jdbcSql, List<String> parameterOrder) {

    public NamedParameterSql {
        parameterOrder = List.copyOf(parameterOrder);
    }

    /** Verwendete Parameternamen ohne Wiederholungen, in Reihenfolge des ersten Auftretens. */
    public Set<String> parameterNames() {
        return new LinkedHashSet<>(parameterOrder);
    }

    public static NamedParameterSql parse(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        List<String> names = new ArrayList<>();
        int n = sql.length();
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            if (c == '\'' || c == '"') {
                int end = skipQuoted(sql, i, c);
                out.append(sql, i, end);
                i = end;
            } else if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                int end = sql.indexOf('\n', i);
                end = end < 0 ? n : end;
                out.append(sql, i, end);
                i = end;
            } else if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                out.append(sql, i, end);
                i = end;
            } else if (c == ':' && i + 1 < n && sql.charAt(i + 1) == ':') {
                out.append("::");
                i += 2;
            } else if (c == ':' && i + 1 < n && isIdentifierStart(sql.charAt(i + 1))) {
                int end = i + 1;
                while (end < n && isIdentifierPart(sql.charAt(end))) {
                    end++;
                }
                names.add(sql.substring(i + 1, end));
                out.append('?');
                i = end;
            } else {
                out.append(c);
                i++;
            }
        }
        return new NamedParameterSql(sql, out.toString(), names);
    }

    /** Liefert die Position nach dem schließenden Anführungszeichen; verdoppelte Zeichen gelten als Escape. */
    static int skipQuoted(String sql, int start, char quote) {
        int i = start + 1;
        while (i < sql.length()) {
            if (sql.charAt(i) == quote) {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return sql.length();
    }

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}
