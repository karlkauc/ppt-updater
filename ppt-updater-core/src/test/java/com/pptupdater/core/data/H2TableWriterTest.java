package com.pptupdater.core.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class H2TableWriterTest {

    @Test
    void makesSimpleSqlNames() {
        assertThat(H2TableWriter.identifier("Umsatz 2025", "T")).isEqualTo("UMSATZ_2025");
        assertThat(H2TableWriter.identifier("Größe (€)", "T")).isEqualTo("GROESSE");
        assertThat(H2TableWriter.identifier("2025", "T")).isEqualTo("_2025");
        assertThat(H2TableWriter.identifier("asOf", "T")).isEqualTo("AS_OF");
        assertThat(H2TableWriter.identifier("fundID", "T")).isEqualTo("FUND_ID");
        assertThat(H2TableWriter.identifier("detail.ytd", "T")).isEqualTo("DETAIL_YTD");
        assertThat(H2TableWriter.identifier("  ", "T")).isEqualTo("T");
        assertThat(H2TableWriter.columnNames(List.of("a", "A", "", "a b")))
                .containsExactly("A", "A_2", "SPALTE_3", "A_B");
    }

    @Test
    void derivesColumnTypes() {
        assertThat(type(1, 2L, null)).isEqualTo(H2TableWriter.ColumnType.INTEGER);
        assertThat(type(1, 2.5)).isEqualTo(H2TableWriter.ColumnType.DECIMAL);
        assertThat(type(new BigDecimal("3.00"))).isEqualTo(H2TableWriter.ColumnType.INTEGER);
        assertThat(type("2025-01-31", LocalDate.of(2025, 2, 28))).isEqualTo(H2TableWriter.ColumnType.DATE);
        assertThat(type("2025-01-31", LocalDateTime.of(2025, 2, 28, 12, 0))).isEqualTo(H2TableWriter.ColumnType.TIMESTAMP);
        assertThat(type("2025-02-30")).as("kein gültiges Datum").isEqualTo(H2TableWriter.ColumnType.TEXT);
        assertThat(type(true, false)).isEqualTo(H2TableWriter.ColumnType.BOOLEAN);
        assertThat(type(1, "x")).isEqualTo(H2TableWriter.ColumnType.TEXT);
        assertThat(type((Object) null)).isEqualTo(H2TableWriter.ColumnType.TEXT);
    }

    private static H2TableWriter.ColumnType type(Object... values) {
        return H2TableWriter.typeOf(Arrays.stream(values).map(v -> Arrays.asList(v)).toList(), 0);
    }
}
