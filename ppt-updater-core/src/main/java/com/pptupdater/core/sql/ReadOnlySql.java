package com.pptupdater.core.sql;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks whether a query only reads.
 *
 * <p>Exactly one statement is required that starts with SELECT or WITH (a trailing
 * semicolon is allowed). Keywords that write, lock or create objects (e.g.
 * {@code DELETE} in {@code WITH … DELETE}, {@code FOR UPDATE}, {@code SELECT … INTO}) are
 * rejected. String literals, quoted identifiers and comments are skipped
 * for this. The check supplements a user with read permissions only, but does not replace it.
 */
public final class ReadOnlySql {

    /** Message when the query does not start with SELECT or WITH. */
    public static String notAQuery() {
        return tr("Nur lesende Abfragen erlaubt (SELECT oder WITH)");
    }

    /** Message for several statements. */
    public static String multipleStatements() {
        return tr("Nur eine Anweisung je Abfrage erlaubt (kein ';' in der Mitte)");
    }

    private static final Pattern START = Pattern.compile("^\\s*(select|with)\\b");

    private static final Pattern FORBIDDEN = Pattern.compile(
            "\\b(insert|update|delete|merge|upsert|drop|create|alter|truncate|grant|revoke|lock|call|into)\\b");

    private ReadOnlySql() {
    }

    /** Empty result if the query is allowed, otherwise a message for the user. */
    public static Optional<String> check(String sql) {
        if (sql == null) {
            return Optional.of(notAQuery());
        }
        String code = mask(sql).toLowerCase(Locale.ROOT);
        if (!START.matcher(code).find()) {
            return Optional.of(notAQuery());
        }
        String trimmed = code.strip();
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.indexOf(';') >= 0) {
            return Optional.of(multipleStatements());
        }
        Matcher m = FORBIDDEN.matcher(trimmed);
        if (m.find()) {
            return Optional.of(tr("Nur lesende Abfragen erlaubt: '%s' ist nicht zulässig",
                    m.group(1).toUpperCase(Locale.ROOT)));
        }
        return Optional.empty();
    }

    /** Replaces literals, quoted identifiers and comments with spaces. */
    static String mask(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int n = sql.length();
        int i = 0;
        while (i < n) {
            char c = sql.charAt(i);
            int end;
            if (c == '\'' || c == '"') {
                end = NamedParameterSql.skipQuoted(sql, i, c);
            } else if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                end = sql.indexOf('\n', i);
                end = end < 0 ? n : end;
            } else if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                end = sql.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
            } else {
                out.append(c);
                i++;
                continue;
            }
            out.append(" ".repeat(end - i));
            i = end;
        }
        return out.toString();
    }
}
