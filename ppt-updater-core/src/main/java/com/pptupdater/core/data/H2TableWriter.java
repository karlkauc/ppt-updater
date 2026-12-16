package com.pptupdater.core.data;

import static com.pptupdater.core.i18n.I18n.tr;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Schreibt Tabellen in eine H2-Datenbank im Speicher. Spaltentypen werden aus den Werten abgeleitet, Tabellen- und
 * Spaltennamen in einfache SQL-Namen umgewandelt (z. B. {@code Umsatz 2025} → {@code UMSATZ_2025}), damit sie in
 * Abfragen ohne Anführungszeichen geschrieben werden können.
 */
public final class H2TableWriter {

    /** Zeilen je Batch beim Einfügen. */
    private static final int BATCH = 1_000;

    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private static final Pattern ISO_DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d{1,9})?)?");

    /** Abgeleiteter Spaltentyp. */
    enum ColumnType {
        BOOLEAN("BOOLEAN"), INTEGER("BIGINT"), DECIMAL("DECFLOAT"), DATE("DATE"), TIMESTAMP("TIMESTAMP"),
        TEXT("VARCHAR");

        final String sql;

        ColumnType(String sql) {
            this.sql = sql;
        }
    }

    private final Connection connection;
    private final Set<String> tables = new LinkedHashSet<>();

    public H2TableWriter(Connection connection) {
        this.connection = Objects.requireNonNull(connection);
    }

    /** Namen der bisher geschriebenen Tabellen (SQL-Namen). */
    public Set<String> tables() {
        return Set.copyOf(tables);
    }

    /** {@code true}, wenn eine Tabelle dieses Namens (nach Umwandlung) bereits geschrieben wurde. */
    public boolean contains(String name) {
        return tables.contains(identifier(name, "TABELLE"));
    }

    /**
     * Legt die Tabelle an (eine vorhandene gleichen Namens wird ersetzt) und füllt sie.
     *
     * @return SQL-Name der Tabelle
     */
    public String write(String name, QueryResult data) throws QueryException {
        String table = identifier(name, "TABELLE");
        List<String> columns = columnNames(data.columns());
        List<ColumnType> types = new ArrayList<>();
        for (int c = 0; c < columns.size(); c++) {
            types.add(typeOf(data.rows(), c));
        }
        StringBuilder create = new StringBuilder("CREATE TABLE \"").append(table).append("\" (");
        StringBuilder insert = new StringBuilder("INSERT INTO \"").append(table).append("\" VALUES (");
        for (int c = 0; c < columns.size(); c++) {
            create.append(c == 0 ? "" : ", ").append('"').append(columns.get(c)).append("\" ").append(types.get(c).sql);
            insert.append(c == 0 ? "?" : ", ?");
        }
        create.append(')');
        insert.append(')');
        try {
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("DROP TABLE IF EXISTS \"" + table + "\"");
                stmt.execute(create.toString());
            }
            try (PreparedStatement stmt = connection.prepareStatement(insert.toString())) {
                int pending = 0;
                for (List<Object> row : data.rows()) {
                    for (int c = 0; c < columns.size(); c++) {
                        stmt.setObject(c + 1, convert(row.get(c), types.get(c)));
                    }
                    stmt.addBatch();
                    if (++pending == BATCH) {
                        stmt.executeBatch();
                        pending = 0;
                    }
                }
                if (pending > 0) {
                    stmt.executeBatch();
                }
            }
            // sonst würde ein Rollback nach einer fehlerhaften Abfrage die Daten verwerfen
            connection.commit();
        } catch (SQLException e) {
            throw new QueryException(tr("Tabelle '%s' konnte nicht angelegt werden: %s", name, e.getMessage()), e);
        }
        tables.add(table);
        return table;
    }

    /** Spaltennamen als SQL-Namen, eindeutig ({@code _2}, {@code _3} …); leere Namen werden zu {@code SPALTE_n}. */
    static List<String> columnNames(List<String> raw) {
        List<String> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            String base = identifier(raw.get(i), "SPALTE_" + (i + 1));
            String name = base;
            for (int n = 2; !used.add(name); n++) {
                name = base + "_" + n;
            }
            result.add(name);
        }
        return result;
    }

    /**
     * Einfacher SQL-Name: Umlaute umschreiben, CamelCase mit {@code _} trennen, Großbuchstaben, andere Zeichen als
     * {@code _}. Beginnt der Name mit einer
     * Ziffer, wird {@code _} vorangestellt.
     */
    public static String identifier(String raw, String fallback) {
        String s = raw == null ? "" : raw.strip()
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
                .replace("Ä", "Ae").replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss")
                // CamelCase trennen: asOf → AS_OF, fundId → FUND_ID
                .replaceAll("([a-z0-9])([A-Z])", "$1_$2")
                .toUpperCase(Locale.ROOT);
        s = s.replaceAll("[^A-Z0-9_]+", "_").replaceAll("_{2,}", "_").replaceAll("^_|_$", "");
        if (s.isEmpty()) {
            return fallback;
        }
        return Character.isDigit(s.charAt(0)) ? "_" + s : s;
    }

    /** Gemeinsamer Typ aller Werte einer Spalte; gemischte Werte werden Text. */
    static ColumnType typeOf(List<List<Object>> rows, int column) {
        ColumnType result = null;
        for (List<Object> row : rows) {
            Object value = row.get(column);
            if (value == null) {
                continue;
            }
            ColumnType type = typeOf(value);
            if (result == null || result == type) {
                result = type;
            } else if (numeric(result) && numeric(type)) {
                result = ColumnType.DECIMAL;
            } else if (temporal(result) && temporal(type)) {
                result = ColumnType.TIMESTAMP;
            } else {
                return ColumnType.TEXT;
            }
        }
        return result == null ? ColumnType.TEXT : result;
    }

    private static boolean numeric(ColumnType t) {
        return t == ColumnType.INTEGER || t == ColumnType.DECIMAL;
    }

    private static boolean temporal(ColumnType t) {
        return t == ColumnType.DATE || t == ColumnType.TIMESTAMP;
    }

    private static ColumnType typeOf(Object value) {
        return switch (value) {
            case Boolean b -> ColumnType.BOOLEAN;
            case Byte b -> ColumnType.INTEGER;
            case Short s -> ColumnType.INTEGER;
            case Integer i -> ColumnType.INTEGER;
            case Long l -> ColumnType.INTEGER;
            case BigInteger i -> i.bitLength() < 64 ? ColumnType.INTEGER : ColumnType.DECIMAL;
            case BigDecimal d -> isLong(d) ? ColumnType.INTEGER : ColumnType.DECIMAL;
            case Number n -> ColumnType.DECIMAL;
            case LocalDate d -> ColumnType.DATE;
            case LocalDateTime dt -> ColumnType.TIMESTAMP;
            case String s when ISO_DATE.matcher(s).matches() && parses(s, false) -> ColumnType.DATE;
            case String s when ISO_DATE_TIME.matcher(s).matches() && parses(s, true) -> ColumnType.TIMESTAMP;
            default -> ColumnType.TEXT;
        };
    }

    private static boolean isLong(BigDecimal d) {
        if (d.signum() == 0) {
            return true;
        }
        BigDecimal stripped = d.stripTrailingZeros();
        return stripped.scale() <= 0 && stripped.toBigInteger().bitLength() < 64;
    }

    private static boolean parses(String s, boolean dateTime) {
        try {
            if (dateTime) {
                LocalDateTime.parse(s.replace(' ', 'T'));
            } else {
                LocalDate.parse(s);
            }
            return true;
        } catch (java.time.format.DateTimeParseException e) {
            return false;
        }
    }

    private static Object convert(Object value, ColumnType type) {
        if (value == null) {
            return null;
        }
        return switch (type) {
            case BOOLEAN -> value;
            case INTEGER -> ((Number) value).longValue();
            case DECIMAL -> value instanceof BigDecimal d ? d : new BigDecimal(value.toString());
            case DATE -> value instanceof LocalDate d ? d : LocalDate.parse(value.toString());
            case TIMESTAMP -> switch (value) {
                case LocalDateTime dt -> dt;
                case LocalDate d -> d.atStartOfDay();
                default -> {
                    String s = value.toString();
                    yield s.length() == 10 ? LocalDate.parse(s).atStartOfDay() : LocalDateTime.parse(s.replace(' ', 'T'));
                }
            };
            case TEXT -> value instanceof BigDecimal d ? d.toPlainString() : value.toString();
        };
    }
}
