package com.pptupdater.ui;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

/**
 * Zerlegt SQL in farbig darzustellende Abschnitte: Schlüsselwörter, Zeichenketten, Kommentare, Zahlen und
 * benannte Parameter ({@code :stichtag}). Liefert CSS-Klassen ({@code sql-keyword} …) für {@link SqlEditor}.
 */
final class SqlHighlighter {

    static final Set<String> KEYWORDS = Set.of(
            "select", "from", "where", "and", "or", "not", "in", "is", "null", "as", "on", "join", "inner", "left",
            "right", "full", "outer", "cross", "group", "by", "order", "having", "union", "all", "distinct", "case",
            "when", "then", "else", "end", "between", "like", "exists", "with", "asc", "desc", "limit", "offset",
            "fetch", "first", "next", "rows", "row", "only", "top", "over", "partition", "coalesce", "nvl", "cast",
            "sum", "avg", "min", "max", "count", "round", "true", "false", "date", "interval", "intersect", "except",
            "minus", "lateral", "using", "nulls", "last", "filter", "within", "recursive", "values");

    private static final Pattern TOKENS = Pattern.compile(
            "(?<comment>--[^\\n]*|/\\*(?s:.*?)(?:\\*/|\\z))"
                    + "|(?<string>'(?:[^']|'')*(?:'|\\z))"
                    + "|(?<quoted>\"[^\"]*(?:\"|\\z))"
                    + "|(?<param>(?<![:\\w]):[A-Za-z_][A-Za-z0-9_]*)"
                    + "|(?<number>\\b\\d+(?:\\.\\d+)?\\b)"
                    + "|(?<word>\\b[A-Za-z_][A-Za-z0-9_]*\\b)");

    private SqlHighlighter() {
    }

    /** Ein farbiger Abschnitt (für Tests und die Hervorhebung). */
    record Token(int start, int end, String styleClass) {
    }

    static List<Token> tokens(String sql) {
        Matcher m = TOKENS.matcher(sql);
        java.util.ArrayList<Token> result = new java.util.ArrayList<>();
        while (m.find()) {
            String style = m.group("comment") != null ? "sql-comment"
                    : m.group("string") != null ? "sql-string"
                    : m.group("quoted") != null ? "sql-identifier"
                    : m.group("param") != null ? "sql-param"
                    : m.group("number") != null ? "sql-number"
                    : KEYWORDS.contains(m.group("word").toLowerCase(Locale.ROOT)) ? "sql-keyword" : null;
            if (style != null) {
                result.add(new Token(m.start(), m.end(), style));
            }
        }
        return result;
    }

    static StyleSpans<Collection<String>> styleSpans(String sql) {
        StyleSpansBuilder<Collection<String>> spans = new StyleSpansBuilder<>();
        int last = 0;
        for (Token t : tokens(sql)) {
            spans.add(List.of(), t.start() - last);
            spans.add(List.of(t.styleClass()), t.end() - t.start());
            last = t.end();
        }
        spans.add(List.of(), sql.length() - last);
        return spans.create();
    }
}
