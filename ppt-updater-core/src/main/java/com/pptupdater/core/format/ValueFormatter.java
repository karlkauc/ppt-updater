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
 * Writes values uniformly, by default in German format; with another locale
 * (e.g. {@code en-GB}) with its decimal and thousands separators, date format and month names.
 *
 * <ul>
 *   <li>Integers: {@code 1.234}</li>
 *   <li>Decimal numbers: {@code 1.234,50} (two decimal places, rounded half up)</li>
 *   <li>Date: {@code 31.10.2026}, timestamp: {@code 31.10.2026 14:30}</li>
 *   <li>{@code null}: empty text</li>
 * </ul>
 *
 * <p>An own pattern overrides the default, e.g. {@code #,##0.0 %} for numbers
 * (Java {@link DecimalFormat}) or {@code MMMM yyyy} for dates
 * ({@link DateTimeFormatter}, month names of the locale).
 *
 * <p>After {@code |} follows the text for empty values, e.g. {@code 0.00 %|-} writes "-" if the value is missing
 * ({@code null} or empty text).
 */
public final class ValueFormatter {

    /** Default: German (Germany). */
    public static final Locale LOCALE = Locale.GERMANY;

    private static final String INTEGER_PATTERN = "#,##0";
    private static final String DECIMAL_PATTERN = "#,##0.00";

    private final Locale locale;
    private final DateTimeFormatter date;
    private final DateTimeFormatter dateTime;
    private final String yes;
    private final String no;

    /** German format. */
    public ValueFormatter() {
        this(LOCALE);
    }

    /**
     * Format for a locale. German-speaking countries write dates as
     * {@code 31.10.2026}, others in the medium format of the country (e.g. {@code 31 Oct 2026} for en-GB).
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

    /** Formats with the default format of the type. */
    public String format(Object value) {
        return format(value, null);
    }

    /**
     * Formats with an own pattern; {@code null} or empty = default format.
     *
     * @throws IllegalArgumentException if the pattern is invalid or does not fit the value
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

    /** true for integers that are written without decimal places. */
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
        // format BigDecimal directly, so that no precision is lost via double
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
