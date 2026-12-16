package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SqlHighlighterTest {

    private static List<String> styled(String sql) {
        return SqlHighlighter.tokens(sql).stream()
                .map(t -> sql.substring(t.start(), t.end()) + "=" + t.styleClass()).toList();
    }

    @Test
    void marksKeywordsParametersStringsNumbersAndComments() {
        String sql = "select nav, 'a:b''c' from fund -- :kein\nwhere id = :fundId and x > 1.5 /* x */";
        assertThat(styled(sql)).containsExactly(
                "select=sql-keyword", "'a:b''c'=sql-string", "from=sql-keyword", "-- :kein=sql-comment",
                "where=sql-keyword", ":fundId=sql-param", "and=sql-keyword", "1.5=sql-number", "/* x */=sql-comment");
    }

    @Test
    void castWithDoubleColonIsNoParameter() {
        assertThat(styled("SELECT x::date, \"Name\" FROM t")).containsExactly(
                "SELECT=sql-keyword", "date=sql-keyword", "\"Name\"=sql-identifier", "FROM=sql-keyword");
    }

    @Test
    void unterminatedStringRunsToTheEnd() {
        assertThat(styled("SELECT 'offen")).containsExactly("SELECT=sql-keyword", "'offen=sql-string");
    }

    @Test
    void styleSpansCoverTheWholeText() {
        String sql = "SELECT 1 FROM dual";
        assertThat(SqlHighlighter.styleSpans(sql).length()).isEqualTo(sql.length());
        assertThat(SqlHighlighter.styleSpans("").length()).isZero();
    }
}
