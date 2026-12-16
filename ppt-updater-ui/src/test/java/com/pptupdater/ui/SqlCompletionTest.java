package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.data.TableInfo;
import java.util.List;
import org.junit.jupiter.api.Test;

class SqlCompletionTest {

    private static final List<TableInfo> TABLES = List.of(
            new TableInfo("FUND", List.of("FUND_ID", "FUND_NAME", "CURRENCY")),
            new TableInfo("FUND_PERFORMANCE", List.of("FUND_ID", "NAV_DATE", "NAV")),
            new TableInfo("RISK_ALLOCATION", List.of("FUND_ID", "RISK_CLASS", "SHARE")));
    private static final List<String> PARAMS = List.of("asOfDate", "fundId");

    /** Suggestions at the position of {@code |}. */
    private static List<String> at(String sqlWithCaret) {
        int caret = sqlWithCaret.indexOf('|');
        String sql = sqlWithCaret.replace("|", "");
        return SqlCompletion.complete(sql, caret, TABLES, PARAMS).suggestions().stream()
                .map(SqlCompletion.Suggestion::text).toList();
    }

    @Test
    void aliasDotOffersOnlyColumnsOfThatTable() {
        assertThat(at("SELECT p.| FROM fund_performance p")).containsExactly("fund_id", "nav_date", "nav");
        assertThat(at("SELECT p.na| FROM fund_performance AS p JOIN fund f ON f.fund_id = p.fund_id"))
                .containsExactly("nav_date", "nav");
        assertThat(at("SELECT f.c| FROM fund_performance p, fund f")).containsExactly("currency");
        assertThat(at("SELECT fund.fund_n| FROM fund")).containsExactly("fund_name");
    }

    @Test
    void afterFromTablesComeFirst() {
        assertThat(at("SELECT * FROM fu|")).startsWith("fund", "fund_performance");
        assertThat(at("SELECT * FROM |")).containsExactly("fund", "fund_performance", "risk_allocation");
    }

    @Test
    void columnsOfReferencedTablesBeforeOthers() {
        List<String> s = at("SELECT n| FROM fund_performance");
        assertThat(s.getFirst()).isEqualTo("nav_date");
        assertThat(s).contains("nav", "not", "null");
        assertThat(at("SELECT r| FROM fund")).containsSubsequence("risk_allocation", "right", "risk_class");
    }

    @Test
    void keywordsFollowTheCaseOfThePrefix() {
        assertThat(at("sel|")).containsExactly("select");
        assertThat(at("SEL|")).containsExactly("SELECT");
    }

    @Test
    void parametersAfterColon() {
        assertThat(at("SELECT * FROM fund WHERE fund_id = :|")).containsExactly("asOfDate", "fundId");
        assertThat(at("SELECT * FROM fund WHERE d = :as|")).containsExactly("asOfDate");
        // a cast with :: is not a parameter
        assertThat(at("SELECT x::d|")).contains("date");
    }

    @Test
    void nothingInsideStringsOrComments() {
        assertThat(at("SELECT 'fu| FROM fund")).isEmpty();
        assertThat(at("SELECT 1 -- fu|")).isEmpty();
        assertThat(at("SELECT 1 /* fu| */")).isEmpty();
        assertThat(at("SELECT 'x' -- c\nFROM fu|")).contains("fund");
    }

    @Test
    void replaceRangeCoversTheStartedWord() {
        var r = SqlCompletion.complete("SELECT fund_na FROM fund", 14, TABLES, PARAMS);
        assertThat(r.replaceFrom()).isEqualTo(7);
        assertThat(r.replaceTo()).isEqualTo(14);
        assertThat(r.prefix()).isEqualTo("fund_na");
        assertThat(r.suggestions()).extracting(SqlCompletion.Suggestion::text).containsExactly("fund_name");
        assertThat(r.suggestions().getFirst().detail()).isEqualTo("fund");
    }

    @Test
    void withoutTablesOnlyKeywords() {
        assertThat(SqlCompletion.complete("SELECT * FR", 11, List.of(), PARAMS).suggestions())
                .extracting(SqlCompletion.Suggestion::text).containsExactly("FROM");
    }
}
