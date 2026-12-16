package com.pptupdater.core.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.format.ValueFormatter;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OutputNamesTest {

    private final ValueFormatter f = new ValueFormatter();
    private final Map<String, Object> params = Map.of("stichtag", LocalDate.of(2026, 10, 31), "fundId", "F/001:A");

    @Test
    void usesIsoDatesAndSanitizesFileNames() {
        assertThat(OutputNames.resolve("Report_{fundId}_{stichtag}.pptx", params, f))
                .isEqualTo("Report_F_001_A_2026-10-31.pptx");
    }

    @Test
    void appliesFormat() {
        assertThat(OutputNames.resolve("Report_{stichtag:yyyyMM}.pptx", params, f)).isEqualTo("Report_202610.pptx");
    }
}
