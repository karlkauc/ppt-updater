package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Security rules for JDBC URLs.
 *
 * <ul>
 *   <li>No password in the URL ({@code password=}, {@code pwd=}, Oracle {@code user/password@}),
 *       because it would otherwise end up in configuration, report and error messages.</li>
 *   <li>H2: {@code INIT} only as {@code RUNSCRIPT FROM '<local file>'} (demo data). Arbitrary
 *       init statements could run program code when connecting.</li>
 * </ul>
 */
public final class JdbcUrls {

    private static final Pattern PASSWORD_PARAM = Pattern.compile("[?;&:,(\\s](password|pwd)\\s*=",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ORACLE_INLINE_PASSWORD = Pattern.compile("^jdbc:oracle:[a-z0-9]+:[^@/]+/[^@]*@",
            Pattern.CASE_INSENSITIVE);

    /** Value of INIT up to the next unescaped semicolon. */
    private static final Pattern H2_INIT = Pattern.compile(";\\s*init\\s*=((?:\\\\;|[^;])*)", Pattern.CASE_INSENSITIVE);

    private static final Pattern H2_RUNSCRIPT = Pattern.compile("\\s*runscript\\s+from\\s+'([^']*)'\\s*",
            Pattern.CASE_INSENSITIVE);

    /** Protocol such as {@code http:} or {@code classpath:}; a single letter is a Windows drive. */
    private static final Pattern URL_SCHEME = Pattern.compile("^[a-z][a-z0-9+.-]+:", Pattern.CASE_INSENSITIVE);

    /** Message when a password is in the URL. */
    public static String passwordInUrl() {
        return tr("Passwort nicht in der JDBC-URL angeben, sondern über 'passwordEnv' oder den Passwortspeicher");
    }

    /** Message for an H2 INIT that is not allowed. */
    public static String h2InitNotAllowed() {
        return tr("H2: INIT ist nur als RUNSCRIPT FROM '<lokale Datei>' erlaubt");
    }

    private JdbcUrls() {
    }

    /** Empty result if the URL is allowed, otherwise a message for the user. */
    public static Optional<String> check(String url) {
        if (url == null) {
            return Optional.empty();
        }
        if (PASSWORD_PARAM.matcher(url).find() || ORACLE_INLINE_PASSWORD.matcher(url).find()) {
            return Optional.of(passwordInUrl());
        }
        if (url.toLowerCase(Locale.ROOT).startsWith("jdbc:h2:")) {
            Matcher init = H2_INIT.matcher(url);
            while (init.find()) {
                Matcher script = H2_RUNSCRIPT.matcher(init.group(1));
                if (!script.matches() || URL_SCHEME.matcher(script.group(1).strip()).find()) {
                    return Optional.of(h2InitNotAllowed());
                }
            }
        }
        return Optional.empty();
    }

    /** Database path of an H2 URL after {@code jdbc:h2:} or {@code jdbc:h2:file:} if it is relative with ./ or ../. */
    private static final Pattern H2_RELATIVE_DB = Pattern.compile("^(jdbc:h2:(?:file:)?)(\\.{1,2}[/\\\\][^;]*)",
            Pattern.CASE_INSENSITIVE);

    /** {@code RUNSCRIPT FROM './…'} or {@code '../…'} in an H2 URL. */
    private static final Pattern H2_RELATIVE_SCRIPT = Pattern.compile(
            "(runscript\\s+from\\s+')(\\.{1,2}[/\\\\][^']*)'", Pattern.CASE_INSENSITIVE);

    /**
     * Resolves relative paths in an H2 URL against {@code baseDir} (typically the folder of {@code datasources.json}):
     * {@code jdbc:h2:file:./database/funds} → {@code jdbc:h2:file:C:/Data/database/funds}, likewise
     * {@code RUNSCRIPT FROM './script.sql'}. Only paths with {@code ./} or {@code ../} count as relative to the file;
     * other URLs stay unchanged.
     */
    public static String resolveRelativeH2(String url, java.nio.file.Path baseDir) {
        if (url == null || baseDir == null || !url.toLowerCase(Locale.ROOT).startsWith("jdbc:h2:")) {
            return url;
        }
        java.nio.file.Path base = baseDir.toAbsolutePath().normalize();
        String result = url;
        Matcher db = H2_RELATIVE_DB.matcher(result);
        if (db.find()) {
            result = db.group(1) + absolute(base, db.group(2)) + result.substring(db.end());
        }
        Matcher script = H2_RELATIVE_SCRIPT.matcher(result);
        StringBuilder sb = new StringBuilder();
        while (script.find()) {
            script.appendReplacement(sb, Matcher.quoteReplacement(script.group(1) + absolute(base, script.group(2))
                    + "'"));
        }
        script.appendTail(sb);
        return sb.toString();
    }

    private static String absolute(java.nio.file.Path base, String relative) {
        return base.resolve(relative.replace('\\', '/')).normalize().toString().replace('\\', '/');
    }

    /** Replaces passwords in texts (e.g. driver messages that repeat the URL) with {@code ***}. */
    public static String maskPasswords(String text) {
        if (text == null) {
            return null;
        }
        return text.replaceAll("(?i)\\b(password|pwd)(\\s*=\\s*)[^;&\\s)]+", "$1$2***");
    }
}
