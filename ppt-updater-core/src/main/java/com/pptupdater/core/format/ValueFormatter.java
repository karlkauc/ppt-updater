package com.pptupdater.core.format;

import static com.pptupdater.core.i18n.I18n.tr;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.Locale;

/**
 * Schreibt Werte einheitlich, standardmäßig im deutschen Format; mit anderer Ländereinstellung
 * (z. B. {@code en-GB}) mit deren Dezimal- und Tausendertrennzeichen, Datumsformat und Monatsnamen.
 *
 * <ul>
 *   <li>Ganzzahlen: {@code 1.234}</li>
 *   <li>Dezimalzahlen: {@code 1.234,50} (zwei Nachkommastellen, kaufmännisch gerundet)</li>
 *   <li>Datum: {@code 31.10.2026}, Zeitstempel: {@code 31.10.2026 14:30}</li>
 *   <li>{@code null}: leerer Text</li>
 * </ul>
 *
 * <p>Ein eigenes Muster überschreibt den Standard, z. B. {@code #,##0.0 %} für Zahlen
 * (Java {@link DecimalFormat}) oder {@code MMMM yyyy} für Datumswerte
 * ({@link DateTimeFormatter}, deutsche Monatsnamen).
 *
 * <p>Nach {@code |} folgt der Text für leere Werte, z. B. {@code 0.00 %|-} schreibt „-“, wenn der Wert fehlt
 * ({@code null} oder leerer Text).
 */
public final class ValueFormatter {

    /** Standard: Deutsch (Deutschland). */
    public static final Locale LOCALE = Locale.GERMANY;

    private static final String INTEGER_PATTERN = "#,##0";
    private static final String DECIMAL_PATTERN = "#,##0.00";

    private final Locale locale;
    private final DateTimeFormatter date;
    private final DateTimeFormatter dateTime;
    private final String yes;
    private final String no;

    /** Deutsches Format. */
    public ValueFormatter() {
        this(LOCALE);
    }

    /**
     * Format für eine Ländereinstellung. Deutschsprachige Länder schreiben Datumswerte als
     * {@code 31.10.2026}, andere im mittleren Format des Landes (z. B. {@code 31 Oct 2026} für en-GB).
     */
    public ValueFormatter(Locale locale) {
        this.locale = locale;
        boolean german = locale.getLanguage().equals("de");
        this.date = german ? DateTimeFormatter.ofPattern("dd.MM.yyyy", locale)
                : DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale);
        this.dateTime = german ? DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", locale)
                : DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM,
                        java.time.format.FormatStyle.SHORT).withLocale(locale);
        this.yes = german ? "Ja" : "Yes";
        this.no = german ? "Nein" : "No";
    }

    public Locale locale() {
        return locale;
    }

    /** Formatiert mit dem Standardformat des Typs. */
    public String format(Object value) {
        return format(value, null);
    }

    /**
     * Formatiert mit einem eigenen Muster; {@code null} oder leer = Standardformat.
     *
     * @throws IllegalArgumentException wenn das Muster ungültig ist oder nicht zum Wert passt
     */
    public String format(Object value, String pattern) {
        if (pattern != null && pattern.indexOf('|') >= 0) {
            int bar = pattern.lastIndexOf('|');
            if (value == null || value instanceof String s && s.isBlank()) {
                return pattern.substring(bar + 1);
            }
            pattern = pattern.substring(0, bar);
        }
        boolean custom = pattern != null && !pattern.isBlank();
        return switch (value) {
            case null -> "";
            case String s -> s;
            case byte[] bytes -> "(Binärdaten, " + bytes.length + " Bytes)";
            case Boolean b -> b ? yes : no;
            case Number n -> number(n, custom ? pattern : defaultPattern(n));
            case LocalDate d -> custom ? temporal(d, pattern) : date.format(d);
            case LocalDateTime dt -> custom ? temporal(dt, pattern) : dateTime.format(dt);
            case OffsetDateTime odt -> custom ? temporal(odt, pattern) : dateTime.format(odt);
            default -> value.toString();
        };
    }

    /** true für Ganzzahlen, die ohne Nachkommastellen geschrieben werden. */
    public static boolean isIntegral(Number n) {
        return n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte
                || n instanceof BigInteger
                || (n instanceof BigDecimal bd && bd.scale() <= 0);
    }

    private static String defaultPattern(Number n) {
        return isIntegral(n) ? INTEGER_PATTERN : DECIMAL_PATTERN;
    }

    private String number(Number n, String pattern) {
        DecimalFormat df;
        try {
            df = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(tr("Ungültiges Zahlenformat '%s'", pattern), e);
        }
        df.setRoundingMode(RoundingMode.HALF_UP);
        // BigDecimal direkt formatieren, damit keine Genauigkeit über double verloren geht
        return n instanceof BigInteger || n instanceof BigDecimal ? df.format(n) : df.format(n.doubleValue());
    }

    private String temporal(TemporalAccessor t, String pattern) {
        try {
            return DateTimeFormatter.ofPattern(pattern, locale).format(t);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            throw new IllegalArgumentException(tr("Ungültiges Datumsformat '%s'", pattern), e);
        }
    }
}
