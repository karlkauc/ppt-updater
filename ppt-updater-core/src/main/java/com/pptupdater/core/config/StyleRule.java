package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.math.BigDecimal;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bedingte Formatierung einer Tabellenzelle, geschrieben als eine Zeile:
 * {@code <spalte> <vergleich> <wert>: <format>, <format>}.
 *
 * <ul>
 *   <li>Vergleiche: {@code <}, {@code <=}, {@code >}, {@code >=}, {@code =}, {@code !=} (auch {@code <>}).
 *       Zahlen werden als Zahl verglichen, alles andere als Text (ohne Beachtung der Groß-/Kleinschreibung);
 *       Text darf in einfachen Anführungszeichen stehen.</li>
 *   <li>Formate: {@code color=RRGGBB} (Schriftfarbe), {@code fill=RRGGBB} (Hintergrund), {@code bold},
 *       {@code italic}; in Tabellen {@code row} (ganze Zeile); bei Formen {@code line=RRGGBB} (Rahmen) und
 *       {@code hidden} (ausblenden).</li>
 * </ul>
 *
 * <p>Beispiele: {@code value_month < 0: color=C00000}, {@code risk_class = 'Hoch': fill=FFC7CE, bold}.
 * Leere Werte erfüllen keinen Vergleich.
 *
 * @param column  Spalte des Abfrageergebnisses, deren Wert geprüft und deren Zelle formatiert wird
 * @param op      Vergleich
 * @param value   Vergleichswert als Text
 * @param color   Schriftfarbe als RRGGBB oder {@code null}
 * @param fill    Hintergrundfarbe als RRGGBB oder {@code null}
 * @param bold    fett
 * @param italic  kursiv
 * @param row     in Tabellen: die ganze Zeile formatieren statt nur die Zelle der Spalte
 * @param line    bei Formen: Rahmenfarbe als RRGGBB oder {@code null}
 * @param hidden  bei Formen: ausblenden
 */
public record StyleRule(String column, String op, String value, String color, String fill, boolean bold,
                        boolean italic, boolean row, String line, boolean hidden) {

    /** Nur Schrift, Hintergrund und fett. */
    public StyleRule(String column, String op, String value, String color, String fill, boolean bold) {
        this(column, op, value, color, fill, bold, false, false, null, false);
    }

    private static final Pattern RULE = Pattern.compile(
            "\\s*([^<>=!:\\s]+)\\s*(<=|>=|!=|<>|<|>|=)\\s*('[^']*'|[^:]*?)\\s*:\\s*(.+)");

    private static final Pattern COLOR = Pattern.compile("#?[0-9A-Fa-f]{6}");

    /**
     * Liest eine Regel.
     *
     * @throws IllegalArgumentException mit verständlicher Meldung, wenn die Regel nicht passt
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

    /** RRGGBB (in Großbuchstaben) oder ein Farbname aus {@code farben.json}, der beim Lauf aufgelöst wird. */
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

    /** Kopie mit aufgelösten Farbnamen (RRGGBB). */
    public StyleRule resolve(ColorConfig colors) {
        return new StyleRule(column, op, value, color == null ? null : colors.require(color),
                fill == null ? null : colors.require(fill), bold, italic, row,
                line == null ? null : colors.require(line), hidden);
    }

    /** Farbe als Bytes für das XML. */
    public static byte[] rgb(String hex) {
        return HexFormat.of().parseHex(hex);
    }

    /** Prüft einen Wert aus dem Abfrageergebnis. */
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
