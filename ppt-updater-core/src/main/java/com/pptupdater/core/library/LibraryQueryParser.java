package com.pptupdater.core.library;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.sql.NamedParameterSql;
import com.pptupdater.core.sql.ReadOnlySql;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest und schreibt Bibliotheks-Abfragen: eine {@code .sql}-Datei, deren erste Kommentarzeilen die Abfrage
 * beschreiben. Die Datei bleibt in jedem SQL-Werkzeug ausführbar.
 *
 * <pre>
 * -- &#64;title.de   Tägliche Kurse eines Fonds
 * -- &#64;title.en   Daily prices of a fund
 * -- &#64;desc.de    NAV je Handelstag bis zum Stichtag,
 * --             aufsteigend sortiert.
 * -- &#64;desc.en    NAV per trading day up to the reporting date, ascending.
 * -- &#64;source     fondsdb
 * -- &#64;tags       wertentwicklung, kurse
 * -- &#64;param  fonds     string             ISIN des Fonds | ISIN of the fund
 * -- &#64;param  jahre     number = 5         Anzahl Jahre | Number of years
 * -- &#64;column datum     date               Kursdatum | Price date
 *
 * SELECT … WHERE isin = :fonds
 * </pre>
 *
 * Der Kopf endet an der ersten Zeile, die nicht mit {@code --} beginnt. Kommentarzeilen ohne {@code @} setzen eine
 * Beschreibung fort; nach anderen Schlüsseln werden sie übergangen.
 */
public final class LibraryQueryParser {

    /** Erlaubte Schlüssel im Kopf. */
    public static final List<String> KEYS = List.of("title.de", "title.en", "desc.de", "desc.en", "source", "tags",
            "param", "column");

    private static final Pattern KEY_LINE = Pattern.compile("--\\s*@([\\w.]+)\\s*(.*)");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][\\w]*");
    /** {@code name typ [= standard | = "standard mit Leerzeichen"] [Beschreibung]}. */
    private static final Pattern PARAM = Pattern.compile(
            "(\\S+)\\s+([A-Za-z]+)(?:\\s*=\\s*(\"[^\"]*\"|\\S+))?\\s*(.*)");
    private static final Pattern COLUMN = Pattern.compile("(\\S+)\\s+(\\S+)\\s*(.*)");
    private static final int WIDTH = 110;

    private LibraryQueryParser() {
    }

    /**
     * Liest eine Bibliotheks-Abfrage und prüft sie (Kopf, nur lesendes SQL, Parameter im SQL und im Kopf gleich).
     *
     * @param library ID der Bibliothek
     * @param id      ID der Abfrage in der Bibliothek
     * @param file    Datei (für Meldungen)
     * @param text    Inhalt der Datei
     * @throws ConfigException mit allen gefundenen Fehlern (mit Zeilennummer)
     */
    public static LibraryQuery parse(String library, String id, Path file, String text) throws ConfigException {
        List<String> problems = new ArrayList<>();
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        if (lines[0].startsWith("\uFEFF")) {
            lines[0] = lines[0].substring(1);
        }
        Map<String, StringBuilder> texts = new LinkedHashMap<>();
        String source = null;
        List<String> tags = new ArrayList<>();
        List<LibraryParameter> parameters = new ArrayList<>();
        List<LibraryColumn> columns = new ArrayList<>();
        String currentText = null;
        int line = 0;
        for (; line < lines.length; line++) {
            String raw = lines[line].strip();
            if (!raw.startsWith("--")) {
                break;
            }
            int number = line + 1;
            Matcher m = KEY_LINE.matcher(raw);
            if (!m.matches()) {
                String continuation = raw.substring(2).strip();
                if (currentText != null && !continuation.isEmpty()) {
                    StringBuilder sb = texts.get(currentText);
                    sb.append(sb.isEmpty() ? "" : " ").append(continuation);
                } else {
                    currentText = null;
                }
                continue;
            }
            String key = m.group(1).toLowerCase(Locale.ROOT);
            String value = m.group(2).strip();
            currentText = null;
            switch (key) {
                case "title.de", "title.en", "desc.de", "desc.en" -> {
                    if (texts.containsKey(key)) {
                        problems.add(tr("Zeile %d: '@%s' ist doppelt", number, key));
                    }
                    texts.put(key, new StringBuilder(value));
                    currentText = key.startsWith("desc") ? key : null;
                }
                case "source" -> source = value;
                case "tags" -> {
                    for (String tag : value.split(",")) {
                        if (!tag.isBlank()) {
                            tags.add(tag.strip());
                        }
                    }
                }
                case "param" -> parseParameter(value, number, parameters, problems);
                case "column" -> parseColumn(value, number, columns, problems);
                default -> problems.add(tr("Zeile %d: unbekannter Schlüssel '@%s'; erlaubt: %s", number, key,
                        String.join(", ", KEYS.stream().map(k -> "@" + k).toList())));
            }
        }
        StringBuilder body = new StringBuilder();
        for (int i = line; i < lines.length; i++) {
            if (body.isEmpty() && lines[i].isBlank()) {
                continue;
            }
            body.append(lines[i]).append('\n');
        }
        String sql = body.toString().stripTrailing();
        LocalizedText title = new LocalizedText(text(texts, "title.de"), text(texts, "title.en"));
        LocalizedText description = new LocalizedText(text(texts, "desc.de"), text(texts, "desc.en"));
        if (title.de().isEmpty()) {
            problems.add(tr("'@title.de' fehlt (Titel auf Deutsch)"));
        }
        if (title.en().isEmpty()) {
            problems.add(tr("'@title.en' fehlt (Titel auf Englisch)"));
        }
        if (sql.isBlank()) {
            problems.add(tr("Die Datei enthält nach dem Kopf keine Abfrage"));
        } else {
            ReadOnlySql.check(sql).ifPresent(problems::add);
            checkParameters(sql, parameters, problems);
        }
        if (!problems.isEmpty()) {
            throw new ConfigException(file == null ? id : file.toString(), problems);
        }
        return new LibraryQuery(library, id, file, title, description, source, tags, parameters, columns, sql);
    }

    /** Hinweise, die eine Abfrage nicht unbrauchbar machen (z. B. Beschreibung nur in einer Sprache). */
    public static List<String> warnings(LibraryQuery query) {
        List<String> warnings = new ArrayList<>();
        if (query.description().isEmpty()) {
            warnings.add(tr("Keine Beschreibung ('@desc.de', '@desc.en')"));
        } else if (query.description().de().isEmpty() || query.description().en().isEmpty()) {
            warnings.add(tr("Beschreibung nur in einer Sprache ('@desc.de', '@desc.en')"));
        }
        for (LibraryParameter p : query.parameters()) {
            if (p.description().de().isEmpty() || p.description().en().isEmpty()) {
                warnings.add(tr("Parameter '%s': Beschreibung fehlt auf Deutsch oder Englisch", p.name()));
            }
        }
        return warnings;
    }

    /** Schreibt eine Abfrage mit Kopf (Gegenstück zu {@link #parse}). */
    public static String format(LibraryQuery query) {
        StringBuilder sb = new StringBuilder();
        textLine(sb, "title.de", query.title().de());
        textLine(sb, "title.en", query.title().en());
        textLine(sb, "desc.de", query.description().de());
        textLine(sb, "desc.en", query.description().en());
        if (query.source() != null) {
            textLine(sb, "source", query.source());
        }
        if (!query.tags().isEmpty()) {
            textLine(sb, "tags", String.join(", ", query.tags()));
        }
        int nameWidth = 1;
        int typeWidth = 1;
        for (LibraryParameter p : query.parameters()) {
            nameWidth = Math.max(nameWidth, p.name().length());
            typeWidth = Math.max(typeWidth, typeSpec(p).length());
        }
        for (LibraryColumn c : query.columns()) {
            nameWidth = Math.max(nameWidth, c.name().length());
            typeWidth = Math.max(typeWidth, json(c.type()).length());
        }
        for (LibraryParameter p : query.parameters()) {
            sb.append(String.format("-- @param  %-" + nameWidth + "s  %-" + typeWidth + "s  %s", p.name(),
                    typeSpec(p), descriptions(p.description())).stripTrailing()).append('\n');
        }
        for (LibraryColumn c : query.columns()) {
            sb.append(String.format("-- @column %-" + nameWidth + "s  %-" + typeWidth + "s  %s", c.name(),
                    json(c.type()), descriptions(c.description())).stripTrailing()).append('\n');
        }
        sb.append('\n').append(query.sql().strip()).append('\n');
        return sb.toString();
    }

    /** JSON-Name eines Typs ({@code date}, {@code string}, {@code number}). */
    public static String json(ParameterType type) {
        return type.name().toLowerCase(Locale.ROOT);
    }

    /** Typ aus seinem JSON-Namen; leer, wenn unbekannt. */
    public static java.util.Optional<ParameterType> type(String name) {
        for (ParameterType t : ParameterType.values()) {
            if (json(t).equalsIgnoreCase(name)) {
                return java.util.Optional.of(t);
            }
        }
        return java.util.Optional.empty();
    }

    private static String typeSpec(LibraryParameter p) {
        if (p.defaultValue() == null) {
            return json(p.type());
        }
        String value = p.defaultValue().contains(" ") ? "\"" + p.defaultValue() + "\"" : p.defaultValue();
        return json(p.type()) + " = " + value;
    }

    private static String descriptions(LocalizedText text) {
        if (text.isEmpty()) {
            return "";
        }
        return text.en().isEmpty() ? text.de() : text.de() + " | " + text.en();
    }

    private static void textLine(StringBuilder sb, String key, String value) {
        String prefix = String.format("-- @%-9s ", key);
        if (value == null || value.isBlank()) {
            return;
        }
        String indent = "--" + " ".repeat(prefix.length() - 2);
        StringBuilder current = new StringBuilder(prefix);
        boolean first = true;
        for (String word : value.strip().split("\\s+")) {
            if (!first && current.length() + 1 + word.length() > WIDTH) {
                sb.append(current.toString().stripTrailing()).append('\n');
                current = new StringBuilder(indent);
                first = true;
            }
            current.append(first ? "" : " ").append(word);
            first = false;
        }
        sb.append(current.toString().stripTrailing()).append('\n');
    }

    private static String text(Map<String, StringBuilder> texts, String key) {
        StringBuilder sb = texts.get(key);
        return sb == null ? "" : sb.toString();
    }

    private static void parseParameter(String value, int line, List<LibraryParameter> parameters,
                                       List<String> problems) {
        Matcher m = PARAM.matcher(value);
        if (!m.matches()) {
            problems.add(tr("Zeile %d: '@param' braucht Name und Typ, z. B. '@param asOfDate date Stichtag | "
                    + "Reporting date'", line));
            return;
        }
        String name = m.group(1);
        if (!NAME.matcher(name).matches()) {
            problems.add(tr("Zeile %d: ungültiger Parametername '%s'", line, name));
            return;
        }
        if (parameters.stream().anyMatch(p -> p.name().equals(name))) {
            problems.add(tr("Zeile %d: Parameter '%s' ist doppelt", line, name));
            return;
        }
        var type = type(m.group(2));
        if (type.isEmpty()) {
            problems.add(tr("Zeile %d: unbekannter Typ '%s'; erlaubt: date, string, number", line, m.group(2)));
            return;
        }
        String defaultValue = m.group(3);
        if (defaultValue != null && defaultValue.length() >= 2 && defaultValue.startsWith("\"")
                && defaultValue.endsWith("\"")) {
            defaultValue = defaultValue.substring(1, defaultValue.length() - 1);
        }
        if (defaultValue != null) {
            try {
                type.get().parse(defaultValue);
            } catch (IllegalArgumentException e) {
                problems.add(tr("Zeile %d: Standardwert von '%s': %s", line, name, e.getMessage()));
            }
        }
        parameters.add(new LibraryParameter(name, type.get(), defaultValue, split(m.group(4))));
    }

    private static void parseColumn(String value, int line, List<LibraryColumn> columns, List<String> problems) {
        Matcher m = COLUMN.matcher(value);
        if (!m.matches()) {
            problems.add(tr("Zeile %d: '@column' braucht Name und Typ, z. B. '@column kurs number NAV'", line));
            return;
        }
        var type = type(m.group(2));
        if (type.isEmpty()) {
            problems.add(tr("Zeile %d: unbekannter Typ '%s'; erlaubt: date, string, number", line, m.group(2)));
            return;
        }
        columns.add(new LibraryColumn(m.group(1), type.get(), split(m.group(3))));
    }

    /** {@code deutsch | english}; ohne {@code |} gilt der Text für beide Sprachen als deutsch. */
    private static LocalizedText split(String text) {
        if (text == null || text.isBlank()) {
            return LocalizedText.EMPTY;
        }
        int bar = text.indexOf('|');
        return bar < 0 ? new LocalizedText(text, "") : new LocalizedText(text.substring(0, bar), text.substring(bar + 1));
    }

    private static void checkParameters(String sql, List<LibraryParameter> parameters, List<String> problems) {
        Set<String> used = new LinkedHashSet<>(NamedParameterSql.parse(sql).parameterNames());
        Set<String> declared = new LinkedHashSet<>();
        parameters.forEach(p -> declared.add(p.name()));
        for (String name : used) {
            if (!declared.contains(name)) {
                problems.add(tr("Die Abfrage verwendet :%s, aber es gibt kein '@param %s'", name, name));
            }
        }
        for (String name : declared) {
            if (!used.contains(name)) {
                problems.add(tr("'@param %s' wird in der Abfrage nicht verwendet", name));
            }
        }
    }
}
