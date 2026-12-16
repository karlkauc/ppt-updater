package com.pptupdater.ui;

import com.pptupdater.core.data.TableInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vorschläge für die Autovervollständigung im {@link SqlEditor}: Spalten, Tabellen, Schlüsselwörter und
 * Parameter passend zum Wort vor dem Cursor. Reine Logik ohne Oberfläche, damit sie sich testen lässt.
 *
 * <p>Regeln: nach {@code alias.} bzw. {@code tabelle.} nur die Spalten dieser Tabelle (Aliase aus
 * {@code FROM/JOIN tabelle [AS] alias}); nach {@code :} nur Parameter; direkt nach {@code FROM}/{@code JOIN}
 * zuerst Tabellen; sonst Spalten der genannten Tabellen, dann Tabellen, Schlüsselwörter und alle übrigen Spalten.
 */
final class SqlCompletion {

    /** Art eines Vorschlags (für die Anzeige im Popup). */
    enum Kind { COLUMN, TABLE, KEYWORD, PARAMETER }

    /** Ein Vorschlag: eingefügter Text, Art und Zusatz (z. B. die Tabelle einer Spalte). */
    record Suggestion(String text, Kind kind, String detail) {
    }

    /**
     * Ergebnis: Vorschläge und der Bereich des Textes, den ein gewählter Vorschlag ersetzt (das angefangene Wort).
     */
    record Result(int replaceFrom, int replaceTo, String prefix, List<Suggestion> suggestions) {

        boolean isEmpty() {
            return suggestions.isEmpty();
        }
    }

    /** Höchstzahl der Vorschläge im Popup. */
    static final int LIMIT = 200;

    private static final Pattern TABLE_REF = Pattern.compile(
            "(?i)\\b(?:from|join)\\s+((?:[A-Za-z_][\\w$]*\\.)?[A-Za-z_][\\w$]*)"
                    + "(?:\\s+(?:as\\s+)?([A-Za-z_][\\w$]*))?");
    private static final Pattern EXTRA_TABLE_REF = Pattern.compile(
            "(?i),\\s*((?:[A-Za-z_][\\w$]*\\.)?[A-Za-z_][\\w$]*)(?:\\s+(?:as\\s+)?([A-Za-z_][\\w$]*))?");
    private static final Set<String> NOT_ALIAS = Set.of("where", "on", "join", "inner", "left", "right", "full",
            "cross", "group", "order", "having", "union", "using", "natural", "outer", "limit", "fetch", "offset",
            "set", "window", "intersect", "except", "minus");
    private static final List<String> KEYWORDS = SqlHighlighter.KEYWORDS.stream()
            .map(k -> k.toUpperCase(Locale.ROOT)).sorted().toList();

    private SqlCompletion() {
    }

    /**
     * Vorschläge für die Cursorposition.
     *
     * @param text       gesamter Text des Editors
     * @param caret      Cursorposition
     * @param tables     Tabellen der Datenquelle (leer, solange nicht geladen)
     * @param parameters Namen der Parameter der Präsentation (ohne Doppelpunkt)
     */
    static Result complete(String text, int caret, List<TableInfo> tables, Collection<String> parameters) {
        caret = Math.max(0, Math.min(caret, text.length()));
        int start = caret;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        String prefix = text.substring(start, caret);
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        char before = start > 0 ? text.charAt(start - 1) : ' ';
        if (insideStringOrComment(text, start)) {
            return new Result(start, caret, prefix, List.of());
        }

        List<Suggestion> result = new ArrayList<>();
        if (before == ':' && (start < 2 || text.charAt(start - 2) != ':')) {
            // Parameter: der Doppelpunkt bleibt stehen
            parameters.stream().filter(p -> p.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)).sorted()
                    .forEach(p -> result.add(new Suggestion(p, Kind.PARAMETER, null)));
            return new Result(start, caret, prefix, limit(result));
        }
        Map<String, TableInfo> byName = new HashMap<>();
        for (TableInfo t : tables) {
            byName.put(t.name().toLowerCase(Locale.ROOT), t);
        }
        Map<String, TableInfo> referenced = referencedTables(text, byName);
        if (before == '.') {
            int qEnd = start - 1;
            int qStart = qEnd;
            while (qStart > 0 && isWordChar(text.charAt(qStart - 1))) {
                qStart--;
            }
            String qualifier = text.substring(qStart, qEnd).toLowerCase(Locale.ROOT);
            TableInfo table = Optional.ofNullable(referenced.get(qualifier)).orElse(byName.get(qualifier));
            if (table != null) {
                for (String c : table.columns()) {
                    if (c.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                        result.add(new Suggestion(lower(c), Kind.COLUMN, lower(table.name())));
                    }
                }
            } else {
                // Schema davor: Tabellen dieses Schemas lassen sich nicht unterscheiden, also alle Tabellen
                addTables(result, tables, lowerPrefix);
            }
            return new Result(start, caret, prefix, limit(result));
        }

        Set<String> seen = new LinkedHashSet<>();
        if (afterTableKeyword(text, start)) {
            addTables(result, tables, lowerPrefix);
            result.forEach(s -> seen.add(s.text()));
        }
        for (TableInfo t : new LinkedHashSet<>(referenced.values())) {
            for (String c : t.columns()) {
                String name = lower(c);
                if (name.startsWith(lowerPrefix) && seen.add(name)) {
                    result.add(new Suggestion(name, Kind.COLUMN, lower(t.name())));
                }
            }
        }
        if (!lowerPrefix.isEmpty()) {
            for (TableInfo t : tables) {
                String name = lower(t.name());
                if (name.startsWith(lowerPrefix) && seen.add(name)) {
                    result.add(new Suggestion(name, Kind.TABLE, null));
                }
            }
            for (String k : KEYWORDS) {
                if (k.toLowerCase(Locale.ROOT).startsWith(lowerPrefix) && seen.add(k.toLowerCase(Locale.ROOT))) {
                    result.add(new Suggestion(keywordCase(k, prefix), Kind.KEYWORD, null));
                }
            }
            for (TableInfo t : tables) {
                for (String c : t.columns()) {
                    String name = lower(c);
                    if (name.startsWith(lowerPrefix) && seen.add(name)) {
                        result.add(new Suggestion(name, Kind.COLUMN, lower(t.name())));
                    }
                }
            }
        }
        return new Result(start, caret, prefix, limit(result));
    }

    /** Tabellen der Abfrage nach Name und Alias (klein geschrieben). */
    static Map<String, TableInfo> referencedTables(String text, Map<String, TableInfo> byName) {
        Map<String, TableInfo> result = new java.util.LinkedHashMap<>();
        String sql = stripCommentsAndStrings(text);
        Matcher m = TABLE_REF.matcher(sql);
        while (m.find()) {
            addReference(result, byName, m.group(1), m.group(2));
            // weitere Tabellen mit Komma: FROM a x, b y
            int pos = m.end();
            Matcher extra = EXTRA_TABLE_REF.matcher(sql);
            while (extra.find(pos) && extra.start() == skipSpaces(sql, pos)) {
                addReference(result, byName, extra.group(1), extra.group(2));
                pos = extra.end();
            }
        }
        return result;
    }

    private static void addReference(Map<String, TableInfo> result, Map<String, TableInfo> byName, String table,
                                     String alias) {
        String name = table.toLowerCase(Locale.ROOT);
        if (name.contains(".")) {
            name = name.substring(name.lastIndexOf('.') + 1);
        }
        TableInfo info = byName.get(name);
        if (info == null) {
            return;
        }
        result.put(name, info);
        if (alias != null && !NOT_ALIAS.contains(alias.toLowerCase(Locale.ROOT))
                && !SqlHighlighter.KEYWORDS.contains(alias.toLowerCase(Locale.ROOT))) {
            result.put(alias.toLowerCase(Locale.ROOT), info);
        }
    }

    private static int skipSpaces(String s, int pos) {
        while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    private static void addTables(List<Suggestion> result, List<TableInfo> tables, String lowerPrefix) {
        for (TableInfo t : tables) {
            if (t.name().toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                result.add(new Suggestion(lower(t.name()), Kind.TABLE, null));
            }
        }
    }

    /** Das Wort vor dem angefangenen Wort ist FROM oder JOIN (auch nach Komma in der FROM-Liste). */
    private static boolean afterTableKeyword(String text, int start) {
        int i = start;
        while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) {
            i--;
        }
        int end = i;
        while (i > 0 && isWordChar(text.charAt(i - 1))) {
            i--;
        }
        String word = text.substring(i, end).toLowerCase(Locale.ROOT);
        return word.equals("from") || word.equals("join") || word.equals("update") || word.equals("into");
    }

    /** true, wenn die Position in einer Zeichenkette oder einem Kommentar liegt. */
    static boolean insideStringOrComment(String text, int pos) {
        boolean string = false;
        for (int i = 0; i < pos; i++) {
            char c = text.charAt(i);
            if (string) {
                if (c == '\'') {
                    string = false;
                }
            } else if (c == '\'') {
                string = true;
            } else if (c == '-' && i + 1 < text.length() && text.charAt(i + 1) == '-') {
                int nl = text.indexOf('\n', i);
                if (nl < 0 || nl >= pos) {
                    return true;
                }
                i = nl;
            } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
                int close = text.indexOf("*/", i + 2);
                if (close < 0 || close + 2 > pos) {
                    return true;
                }
                i = close + 1;
            }
        }
        return string;
    }

    private static String stripCommentsAndStrings(String text) {
        return text.replaceAll("--[^\\n]*", " ").replaceAll("(?s)/\\*.*?(\\*/|\\z)", " ")
                .replaceAll("'(?:[^']|'')*'?", "''");
    }

    /** Schlüsselwörter in der Schreibweise des angefangenen Worts (klein, wenn klein begonnen). */
    private static String keywordCase(String keyword, String prefix) {
        return !prefix.isEmpty() && Character.isLowerCase(prefix.charAt(0)) ? keyword.toLowerCase(Locale.ROOT)
                : keyword;
    }

    private static String lower(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    private static List<Suggestion> limit(List<Suggestion> list) {
        return list.size() > LIMIT ? List.copyOf(list.subList(0, LIMIT)) : List.copyOf(list);
    }
}
