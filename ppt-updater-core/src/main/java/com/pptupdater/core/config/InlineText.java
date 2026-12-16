package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Textform fester Werte zum Bearbeiten in der Oberfläche: je Tabelle eine Zeile {@code [name]}, darunter die
 * Spaltennamen und die Zeilen, Werte durch {@code ;} getrennt.
 *
 * <pre>
 * [ziele]
 * fonds;ziel
 * A;5,0
 * B;4,2
 * </pre>
 *
 * <p>Ganze Zahlen und Dezimalzahlen (Komma oder Punkt, ohne Tausendertrennzeichen) werden Zahlen, {@code true} und
 * {@code false} Wahrheitswerte, leere Felder {@code null}; alles andere ist Text. Text in Anführungszeichen bleibt Text
 * (z. B. {@code "007"}), {@code ""} steht darin für ein Anführungszeichen.
 */
public final class InlineText {

    private static final Pattern INTEGER = Pattern.compile("-?\\d{1,18}");
    private static final Pattern DECIMAL = Pattern.compile("-?\\d+[.,]\\d+");
    private static final Pattern HEADER = Pattern.compile("\\[(.*)]");

    /**
     * Ergebnis des Einlesens.
     *
     * @param tables   gelesene Tabellen (auch bei Problemen, soweit lesbar)
     * @param problems Hinweise in der gewählten Sprache; leer = fehlerfrei
     */
    public record Parsed(Map<String, InlineTable> tables, List<String> problems) {
    }

    private InlineText() {
    }

    /**
     * Textform der Tabellen.
     *
     * @param decimalComma {@code true}: Dezimalzahlen mit Komma (deutsch), sonst mit Punkt
     */
    public static String format(Map<String, InlineTable> tables, boolean decimalComma) {
        StringBuilder out = new StringBuilder();
        for (var e : tables.entrySet()) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            out.append('[').append(e.getKey()).append("]\n");
            List<Object> header = new ArrayList<>(e.getValue().columns());
            out.append(line(header, decimalComma, true)).append('\n');
            for (List<Object> row : e.getValue().rows()) {
                out.append(line(row, decimalComma, false)).append('\n');
            }
        }
        return out.toString();
    }

    private static String line(List<Object> values, boolean decimalComma, boolean header) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.append(';');
            }
            out.append(cell(values.get(i), decimalComma, header));
        }
        return out.toString();
    }

    private static String cell(Object value, boolean decimalComma, boolean header) {
        return switch (value) {
            case null -> "";
            case Boolean b -> b.toString();
            case Number n -> {
                String plain = n instanceof BigDecimal d ? d.toPlainString() : new BigDecimal(n.toString()).toPlainString();
                yield decimalComma ? plain.replace('.', ',') : plain;
            }
            default -> {
                String s = value.toString();
                boolean quote = s.isEmpty() || s.contains(";") || s.contains("\"") || !s.equals(s.strip())
                        || (!header && (INTEGER.matcher(s).matches() || DECIMAL.matcher(s).matches()
                                || s.equals("true") || s.equals("false")));
                yield quote ? '"' + s.replace("\"", "\"\"") + '"' : s;
            }
        };
    }

    /** Liest die Textform; Probleme werden gemeldet, lesbare Teile trotzdem übernommen. */
    public static Parsed parse(String text) {
        Map<String, InlineTable> tables = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        String name = null;
        List<String> columns = null;
        List<List<Object>> rows = new ArrayList<>();
        String[] lines = text == null ? new String[0] : text.split("\\R", -1);
        for (int n = 0; n < lines.length; n++) {
            String line = lines[n].strip();
            if (line.isEmpty()) {
                continue;
            }
            var header = HEADER.matcher(line);
            if (header.matches()) {
                if (name != null) {
                    put(tables, name, columns, rows, problems);
                }
                name = header.group(1).strip();
                columns = null;
                rows = new ArrayList<>();
                if (name.isEmpty()) {
                    problems.add(tr("Zeile %d: Tabellenname fehlt", n + 1));
                }
                continue;
            }
            if (name == null) {
                problems.add(tr("Zeile %d: zuerst einen Tabellennamen in eckigen Klammern angeben, z. B. [ziele]", n + 1));
                name = "";
            }
            List<Object> values = split(line, problems, n + 1);
            if (columns == null) {
                columns = values.stream().map(v -> v == null ? "" : v.toString()).toList();
            } else {
                if (values.size() != columns.size()) {
                    problems.add(tr("Zeile %d: %d Werte, erwartet %d", n + 1, values.size(), columns.size()));
                }
                rows.add(values);
            }
        }
        if (name != null) {
            put(tables, name, columns, rows, problems);
        }
        return new Parsed(tables, problems);
    }

    private static void put(Map<String, InlineTable> tables, String name, List<String> columns,
                            List<List<Object>> rows, List<String> problems) {
        if (name.isEmpty()) {
            return;
        }
        if (columns == null) {
            problems.add(tr("Tabelle '%s': Zeile mit den Spaltennamen fehlt", name));
        }
        if (tables.containsKey(name)) {
            problems.add(tr("Tabelle '%s' ist doppelt vorhanden", name));
        }
        tables.put(name, new InlineTable(columns == null ? List.of() : columns, rows));
    }

    /** Teilt eine Zeile an {@code ;} und wandelt die Werte um. */
    private static List<Object> split(String line, List<String> problems, int lineNo) {
        List<Object> values = new ArrayList<>();
        int i = 0;
        while (true) {
            // Leerraum vor dem Wert überspringen
            while (i < line.length() && line.charAt(i) == ' ') {
                i++;
            }
            if (i < line.length() && line.charAt(i) == '"') {
                StringBuilder s = new StringBuilder();
                i++;
                boolean closed = false;
                while (i < line.length()) {
                    char c = line.charAt(i++);
                    if (c == '"') {
                        if (i < line.length() && line.charAt(i) == '"') {
                            s.append('"');
                            i++;
                        } else {
                            closed = true;
                            break;
                        }
                    } else {
                        s.append(c);
                    }
                }
                if (!closed) {
                    problems.add(tr("Zeile %d: Anführungszeichen nicht geschlossen", lineNo));
                }
                values.add(s.toString());
                while (i < line.length() && line.charAt(i) != ';') {
                    i++;
                }
            } else {
                int end = line.indexOf(';', i);
                String raw = (end < 0 ? line.substring(i) : line.substring(i, end)).strip();
                values.add(value(raw));
                i = end < 0 ? line.length() : end;
            }
            if (i >= line.length()) {
                return values;
            }
            i++; // ';'
        }
    }

    private static Object value(String raw) {
        if (raw.isEmpty()) {
            return null;
        }
        if (INTEGER.matcher(raw).matches()) {
            return Long.valueOf(raw);
        }
        if (DECIMAL.matcher(raw).matches()) {
            return new BigDecimal(raw.replace(',', '.'));
        }
        if (raw.equals("true") || raw.equals("false")) {
            return Boolean.valueOf(raw);
        }
        return raw;
    }
}
