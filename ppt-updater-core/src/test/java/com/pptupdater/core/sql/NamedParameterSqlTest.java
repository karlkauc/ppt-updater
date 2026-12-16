package com.pptupdater.core.sql;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NamedParameterSqlTest {

    @Test
    void replacesNamedParametersInOrder() {
        var sql = NamedParameterSql.parse(
                "SELECT * FROM t WHERE a = :fundId AND d <= :asOfDate AND b = :fundId");
        assertThat(sql.jdbcSql()).isEqualTo("SELECT * FROM t WHERE a = ? AND d <= ? AND b = ?");
        assertThat(sql.parameterOrder()).containsExactly("fundId", "asOfDate", "fundId");
        assertThat(sql.parameterNames()).containsExactly("fundId", "asOfDate");
    }

    @Test
    void ignoresLiteralsCommentsAndCasts() {
        var sql = NamedParameterSql.parse("""
                SELECT ':nein', "a:b", x::date, 'it''s :auch_nicht' -- :kommentar
                /* :block */ FROM t WHERE y = :ja""");
        assertThat(sql.parameterOrder()).containsExactly("ja");
        assertThat(sql.jdbcSql()).contains("':nein'", "\"a:b\"", "x::date", "'it''s :auch_nicht'",
                "-- :kommentar", "/* :block */").endsWith("y = ?");
    }

    @Test
    void ignoresColonWithoutName() {
        var sql = NamedParameterSql.parse("SELECT a : b, :1 FROM t");
        assertThat(sql.parameterOrder()).isEmpty();
        assertThat(sql.jdbcSql()).isEqualTo("SELECT a : b, :1 FROM t");
    }
}
