package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.math.BigDecimal;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conditional formatting of a table cell, written as one line:
 * {@code <column> <comparison> <value>: <format>, <format>}.
 *
 * <ul>
 *   <li>Comparisons: {@code <}, {@code <=}, {@code >}, {@code >=}, {@code =}, {@code !=} (also {@code <>}).
 *       Numbers are compared as numbers, everything else as text (ignoring case);
 *       text may be in single quotes.</li>
 *   <li>Formats: {@code color=RRGGBB} (font color), {@code fill=RRGGBB} (background), {@code bold},
 *       {@code italic}; in tables {@code row} (whole row); for shapes {@code line=RRGGBB} (outline) and
 *       {@code hidden} (hide).</li>
 * </ul>
 *
 * <p>Examples: {@code value_month < 0: color=C00000}, {@code risk_class = 'High': fill=FFC7CE, bold}.
 * Empty values meet no comparison.
 *
 * @param column  column of the query result whose value is checked and whose cell is formatted
 * @param op      comparison
 * @param value   comparison value as text
 * @param color   font color as RRGGBB or {@code null}
 * @param fill    background color as RRGGBB or {@code null}
 * @param bold    bold
 * @param italic  italic
 * @param row     in tables: format the whole row instead of only the cell of the column
 * @param line    for shapes: outline color as RRGGBB or {@code null}
 * @param hidden  for shapes: hide
 */
public record StyleRule(String column, String op, String value, String color, String fill, boolean bold,
                        boolean italic, boolean row, String line, boolean hidden) {

    /** Font, background and bold only. */
    public StyleRule(String column, String op, String value, String color, String fill, boolean bold) {
        this(column, op, value, color, fill, bold, false, false, null, false);
    }

    private static final Pattern RULE = Pattern.compile(
            "\\s*([^<>=!:\\s]+)\\s*(<=|>=|!=|<>|<|>|=)\\s*('[^']*'|[^:]*?)\\s*:\\s*(.+)");

    private static final Pattern COLOR = Pattern.compile("#?[0-9A-Fa-f]{6}");

    /**
     * Reads a rule.
     *
     * @throws IllegalArgumentException with an understandable message if the rule does not match
     */
    public static StyleRule parse(String text) {
        Matcher m = RULE.matcher(text == null ? "" : text);
        if (!m.matches()) {
            throw new IllegalArgumentException(tr("Regel '%s' nicht lesbar; erwartet z. B. "
                    + "\"value_month < 0: color=C00000\"", text));
        }
        String value = m.group(3).strip();
        if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
            value = value.substring(1, value.length() - 1);
        }
        String color = null;
        String fill = null;
        String line = null;
        boolean bold = false;
        boolean italic = false;
        boolean row = false;
        boolean hidden = false;
        for (String part : m.group(4).split(",")) {
            String p = part.strip();
            String key = p.contains("=") ? p.substring(0, p.indexOf('=')).strip().toLowerCase(Locale.ROOT)
                    : p.toLowerCase(Locale.ROOT);
            String arg = p.contains("=") ? p.substring(p.indexOf('=') + 1).strip() : null;
            switch (key) {
                case "color" -> color = color(arg, text);
                case "fill" -> fill = color(arg, text);
                case "bold" -> bold = true;
                case "italic" -> italic = true;
                case "row" -> row = true;
                case "line" -> line = color(arg, text);
                case "hidden" -> hidden = true;
                default -> throw new IllegalArgumentException(tr("Regel '%s': unbekanntes Format '%s'; "
                        + "erlaubt: color=RRGGBB, fill=RRGGBB, line=RRGGBB, bold, italic, row, hidden (statt RRGGBB auch Farbnamen)", text, p));
            }
        }
        String op = m.group(2).equals("<>") ? "!=" : m.group(2);
        return new StyleRule(m.group(1), op, value, color, fill, bold, italic, row, line, hidden);
    }

    /** RRGGBB (in upper case) or a color name from {@code colors.json} that is resolved during the run. */
    private static String color(String arg, String text) {
        if (arg != null && ColorConfig.isName(arg)) {
            return arg.strip();
        }
        if (arg == null || !COLOR.matcher(arg).matches()) {
            throw new IllegalArgumentException(tr("Regel '%s': Farbe '%s' ist kein Wert wie C00000 (RRGGBB) und "
                    + "kein Farbname", text, arg));
        }
        return arg.replace("#", "").toUpperCase(Locale.ROOT);
    }

    /** Copy with resolved color names (RRGGBB). */
    public StyleRule resolve(ColorConfig colors) {
        return new StyleRule(column, op, value, color == null ? null : colors.require(color),
                fill == null ? null : colors.require(fill), bold, italic, row,
                line == null ? null : colors.require(line), hidden);
    }

    /** Color as bytes for the XML. */
    public static byte[] rgb(String hex) {
        return HexFormat.of().parseHex(hex);
    }

    /** Checks a value from the query result. */
    public boolean matches(Object actual) {
        if (actual == null) {
            return false;
        }
        int cmp;
        BigDecimal expected = number(value);
        if (actual instanceof Number n && expected != null) {
            cmp = new BigDecimal(n.toString()).compareTo(expected);
        } else {
            String a = actual instanceof java.time.LocalDate d
                    ? d.toString() : actual.toString().strip();
            cmp = a.compareToIgnoreCase(value);
        }
        return switch (op) {
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            case ">=" -> cmp >= 0;
            case "=" -> cmp == 0;
            default -> cmp != 0;
        };
    }

    private static BigDecimal number(String text) {
        try {
            return new BigDecimal(text.replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
