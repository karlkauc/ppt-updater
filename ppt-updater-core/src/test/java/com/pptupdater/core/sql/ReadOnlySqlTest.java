package com.pptupdater.core.sql;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ReadOnlySqlTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1",
            "select * from t;",
            "-- Kommentar\n/* noch einer */ WITH x AS (SELECT 1 AS a) SELECT a FROM x",
            "SELECT 'DELETE; DROP' AS text, \"update\" FROM t -- insert",
            "SELECT update_date, created_by FROM t WHERE deleted_flag = 0",
            "SELECT a::date FROM t"})
    void acceptsReadingQueries(String sql) {
        assertThat(ReadOnlySql.check(sql)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"UPDATE t SET a = 1", "DELETE FROM t", "  call proc()", "", "/* SELECT */ DROP TABLE t"})
    void rejectsNonQueries(String sql) {
        assertThat(ReadOnlySql.check(sql)).contains(ReadOnlySql.notAQuery());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SELECT 1; DELETE FROM t", "SELECT 1;\nSELECT 2;"})
    void rejectsMultipleStatements(String sql) {
        assertThat(ReadOnlySql.check(sql)).contains(ReadOnlySql.multipleStatements());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WITH d AS (DELETE FROM t RETURNING *) SELECT * FROM d",
            "SELECT * FROM t FOR UPDATE",
            "SELECT * INTO kopie FROM t",
            "WITH x AS (SELECT 1) INSERT INTO t SELECT * FROM x",
            "SELECT * FROM t LOCK IN SHARE MODE"})
    void rejectsWritingOrLockingKeywords(String sql) {
        assertThat(ReadOnlySql.check(sql)).hasValueSatisfying(m -> assertThat(m).contains("ist nicht zulässig"));
    }
}
