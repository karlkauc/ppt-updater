package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Typ eines Laufparameters. */
public enum ParameterType {

    @JsonProperty("date")
    DATE,

    @JsonProperty("string")
    STRING,

    @JsonProperty("number")
    NUMBER;

    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    /**
     * Relative date, e.g. {@code endOfMonth(-1)} = last day of the previous month. The German names
     * ({@code heute}, {@code monatsanfang}, {@code monatsende}, {@code quartalsende}, {@code jahresende}) are
     * accepted as aliases.
     */
    private static final Pattern RELATIVE_DATE = Pattern.compile(
            "(today|startOfMonth|endOfMonth|endOfQuarter|endOfYear"
                    + "|heute|monatsanfang|monatsende|quartalsende|jahresende)"
                    + "\\s*(?:\\(\\s*([+-]?\\d{1,4})\\s*\\))?",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern GERMAN_NUMBER = Pattern.compile("[+-]?\\d{1,3}(\\.\\d{3})*(,\\d+)?|[+-]?\\d+,\\d+");

    /**
     * Wandelt einen eingegebenen Wert in den Typ um; relative Datumsangaben gelten ab heute.
     *
     * @throws IllegalArgumentException wenn der Wert nicht passt
     * @see #parse(String, LocalDate)
     */
    public Object parse(String raw) {
        return parse(raw, LocalDate.now());
    }

    /**
     * Wandelt einen eingegebenen Wert in den Typ um.
     *
     * <ul>
     *   <li>Date: {@code 2026-10-31}, {@code 31.10.2026} or relative to {@code today}:
     *       {@code today}, {@code startOfMonth}, {@code endOfMonth}, {@code endOfQuarter},
     *       {@code endOfYear} (German aliases accepted), each optionally with an offset in days, months,
     *       quarters or years, e.g. {@code endOfMonth(-1)}.</li>
     *   <li>Zahl: {@code 1234.5}, {@code 1234,5} oder {@code 1.234,5}.</li>
     * </ul>
     *
     * @throws IllegalArgumentException wenn der Wert nicht passt
     */
    public Object parse(String raw, LocalDate today) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(tr("Wert fehlt"));
        }
        String value = raw.strip();
        return switch (this) {
            case STRING -> value;
            case DATE -> parseDate(value, today);
            case NUMBER -> parseNumber(value);
        };
    }

    /** {@code true} if the value is a relative date such as {@code endOfMonth(-1)} (or a German alias). */
    public static boolean isRelativeDate(String raw) {
        return raw != null && RELATIVE_DATE.matcher(raw.strip()).matches();
    }

    private static LocalDate parseDate(String value, LocalDate today) {
        Matcher relative = RELATIVE_DATE.matcher(value);
        if (relative.matches()) {
            int offset = relative.group(2) == null ? 0 : Integer.parseInt(relative.group(2));
            YearMonth month = YearMonth.from(today);
            return switch (relative.group(1).toLowerCase(Locale.ROOT)) {
                case "today", "heute" -> today.plusDays(offset);
                case "startofmonth", "monatsanfang" -> month.plusMonths(offset).atDay(1);
                case "endofmonth", "monatsende" -> month.plusMonths(offset).atEndOfMonth();
                case "endofquarter", "quartalsende" -> YearMonth.of(today.getYear(), (today.getMonthValue() - 1) / 3 * 3 + 3)
                        .plusMonths(3L * offset).atEndOfMonth();
                default -> LocalDate.of(today.getYear() + offset, 12, 31);
            };
        }
        try {
            return value.contains(".") ? LocalDate.parse(value, GERMAN_DATE) : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(tr("'%s' ist kein gültiges Datum (erwartet 2026-10-31, "
                    + "31.10.2026 oder z. B. endOfMonth(-1))", value), e);
        }
    }

    private static BigDecimal parseNumber(String value) {
        String plain = GERMAN_NUMBER.matcher(value).matches()
                ? value.replace(".", "").replace(',', '.') : value;
        try {
            return new BigDecimal(plain);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(tr("'%s' ist keine gültige Zahl (erwartet z. B. 1234,5)", value), e);
        }
    }
}
