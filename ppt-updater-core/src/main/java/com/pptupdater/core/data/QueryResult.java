package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;

/**
 * Result of a query: column names and rows.
 *
 * <p>Values are normalized: numbers as {@link Number} (mostly {@link java.math.BigDecimal}),
 * dates as {@link java.time.LocalDate} or {@link java.time.LocalDateTime},
 * texts as {@link String}, missing values as {@code null}.
 *
 * <p>Column names are looked up ignoring case, because Oracle returns
 * unquoted names in upper case.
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
            // null values are allowed, hence no List.copyOf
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

    /** Position of the column, ignoring case. */
    public OptionalInt columnIndex(String name) {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).equalsIgnoreCase(name)) {
                return OptionalInt.of(i);
            }
        }
        return OptionalInt.empty();
    }

    /**
     * Position of the column.
     *
     * @throws IllegalArgumentException with a list of the available columns if it is missing
     */
    public int requireColumn(String name) {
        return columnIndex(name).orElseThrow(() -> new IllegalArgumentException(
                tr("Spalte '%s' fehlt im Abfrageergebnis; vorhanden: %s", name, columns)));
    }

    public Object value(int row, String column) {
        return rows.get(row).get(requireColumn(column));
    }

    /**
     * Checksum (SHA-256) over column names and values in a fixed text form; equal data gives
     * the same checksum, regardless of formats.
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

    /** Short description for the report, e.g. "3 rows, columns [A, B]". */
    public String summary() {
        return rows.size() == 1 ? tr("%d Zeile, Spalten %s", rows.size(), columns)
                : tr("%d Zeilen, Spalten %s", rows.size(), columns);
    }

    @Override
    public String toString() {
        return "QueryResult[" + summary().toLowerCase(Locale.ROOT) + "]";
    }
}
