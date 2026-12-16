package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sicherheitsregeln für JDBC-URLs.
 *
 * <ul>
 *   <li>Kein Passwort in der URL ({@code password=}, {@code pwd=}, Oracle {@code benutzer/passwort@}),
 *       denn es landet sonst in Konfiguration, Protokoll und Fehlermeldungen.</li>
 *   <li>H2: {@code INIT} nur als {@code RUNSCRIPT FROM '<lokale Datei>'} (Demo-Daten). Beliebige
 *       Init-Anweisungen könnten beim Verbinden Programmcode ausführen.</li>
 * </ul>
 */
public final class JdbcUrls {

    private static final Pattern PASSWORD_PARAM = Pattern.compile("[?;&:,(\\s](password|pwd)\\s*=",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ORACLE_INLINE_PASSWORD = Pattern.compile("^jdbc:oracle:[a-z0-9]+:[^@/]+/[^@]*@",
            Pattern.CASE_INSENSITIVE);

    /** Wert von INIT bis zum nächsten nicht maskierten Semikolon. */
    private static final Pattern H2_INIT = Pattern.compile(";\\s*init\\s*=((?:\\\\;|[^;])*)", Pattern.CASE_INSENSITIVE);

    private static final Pattern H2_RUNSCRIPT = Pattern.compile("\\s*runscript\\s+from\\s+'([^']*)'\\s*",
            Pattern.CASE_INSENSITIVE);

    /** Protokoll wie {@code http:} oder {@code classpath:}; ein einzelner Buchstabe ist ein Windows-Laufwerk. */
    private static final Pattern URL_SCHEME = Pattern.compile("^[a-z][a-z0-9+.-]+:", Pattern.CASE_INSENSITIVE);

    /** Meldung, wenn ein Passwort in der URL steht. */
    public static String passwordInUrl() {
        return tr("Passwort nicht in der JDBC-URL angeben, sondern über 'passwordEnv' oder den Passwortspeicher");
    }

    /** Meldung bei unzulässigem H2-INIT. */
    public static String h2InitNotAllowed() {
        return tr("H2: INIT ist nur als RUNSCRIPT FROM '<lokale Datei>' erlaubt");
    }

    private JdbcUrls() {
    }

    /** Leeres Ergebnis, wenn die URL zulässig ist, sonst eine Meldung für den Anwender. */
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

    /** Datenbankpfad einer H2-URL nach {@code jdbc:h2:} bzw. {@code jdbc:h2:file:}, wenn er relativ mit ./ oder ../ ist. */
    private static final Pattern H2_RELATIVE_DB = Pattern.compile("^(jdbc:h2:(?:file:)?)(\\.{1,2}[/\\\\][^;]*)",
            Pattern.CASE_INSENSITIVE);

    /** {@code RUNSCRIPT FROM './…'} bzw. {@code '../…'} in einer H2-URL. */
    private static final Pattern H2_RELATIVE_SCRIPT = Pattern.compile(
            "(runscript\\s+from\\s+')(\\.{1,2}[/\\\\][^']*)'", Pattern.CASE_INSENSITIVE);

    /**
     * Löst relative Pfade in einer H2-URL gegen {@code baseDir} auf (typisch: Ordner der {@code datasources.json}):
     * {@code jdbc:h2:file:./datenbank/fonds} → {@code jdbc:h2:file:C:/Daten/datenbank/fonds}, ebenso
     * {@code RUNSCRIPT FROM './skript.sql'}. Nur Pfade mit {@code ./} oder {@code ../} gelten als relativ zur Datei;
     * andere URLs bleiben unverändert.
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

    /** Ersetzt Passwörter in Texten (z. B. Treibermeldungen, die die URL wiederholen) durch {@code ***}. */
    public static String maskPasswords(String text) {
        if (text == null) {
            return null;
        }
        return text.replaceAll("(?i)\\b(password|pwd)(\\s*=\\s*)[^;&\\s)]+", "$1$2***");
    }
}
