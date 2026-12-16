package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;

/**
 * Ergebnis einer Abfrage: Spaltennamen und Zeilen.
 *
 * <p>Werte sind normalisiert: Zahlen als {@link Number} (meist {@link java.math.BigDecimal}),
 * Datumswerte als {@link java.time.LocalDate} bzw. {@link java.time.LocalDateTime},
 * Texte als {@link String}, fehlende Werte als {@code null}.
 *
 * <p>Spaltennamen werden ohne Beachtung der Groß-/Kleinschreibung gesucht, weil Oracle
 * unquotierte Namen in Großbuchstaben liefert.
 */
public record QueryResult(List<String> columns, List<List<Object>> rows) {

    public QueryResult {
        columns = List.copyOf(columns);
        List<List<Object>> copy = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            if (row.size() != columns.size()) {
                throw new IllegalArgumentException(
                        tr("Zeile hat %d Werte, erwartet %d", row.size(), columns.size()));
            }
            // null-Werte sind erlaubt, daher keine List.copyOf
            copy.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        rows = Collections.unmodifiableList(copy);
    }

    public int rowCount() {
        return rows.size();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    /** Position der Spalte, ohne Beachtung der Groß-/Kleinschreibung. */
    public OptionalInt columnIndex(String name) {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).equalsIgnoreCase(name)) {
                return OptionalInt.of(i);
            }
        }
        return OptionalInt.empty();
    }

    /**
     * Position der Spalte.
     *
     * @throws IllegalArgumentException mit Liste der vorhandenen Spalten, wenn sie fehlt
     */
    public int requireColumn(String name) {
        return columnIndex(name).orElseThrow(() -> new IllegalArgumentException(
                tr("Spalte '%s' fehlt im Abfrageergebnis; vorhanden: %s", name, columns)));
    }

    public Object value(int row, String column) {
        return rows.get(row).get(requireColumn(column));
    }

    /**
     * Prüfsumme (SHA-256) über Spaltennamen und Werte in einer festen Textform; gleiche Daten ergeben
     * dieselbe Prüfsumme, unabhängig von Formaten.
     */
    public String sha256() {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder(String.join("\u001f", columns)).append('\u001e');
            for (List<Object> row : rows) {
                for (Object v : row) {
                    sb.append(switch (v) {
                        case null -> "\u0000";
                        case java.math.BigDecimal bd -> bd.stripTrailingZeros().toPlainString();
                        case byte[] b -> java.util.Base64.getEncoder().encodeToString(b);
                        default -> v.toString();
                    }).append('\u001f');
                }
                sb.append('\u001e');
            }
            return java.util.HexFormat.of().formatHex(digest.digest(
                    sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Kurzbeschreibung für das Protokoll, z. B. "3 Zeilen, Spalten [A, B]". */
    public String summary() {
        return rows.size() == 1 ? tr("%d Zeile, Spalten %s", rows.size(), columns)
                : tr("%d Zeilen, Spalten %s", rows.size(), columns);
    }

    @Override
    public String toString() {
        return "QueryResult[" + summary().toLowerCase(Locale.ROOT) + "]";
    }
}
