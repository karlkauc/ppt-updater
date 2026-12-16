package com.pptupdater.core.library;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pptupdater.core.config.ParameterType;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class QueryArgumentsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    private final LibraryQuery query = new LibraryQuery("b", "q", Path.of("q.sql"), new LocalizedText("T", "T"),
            null, null, null, java.util.List.of(
            new LibraryParameter("fund", ParameterType.STRING, null, null),
            new LibraryParameter("asOfDate", ParameterType.DATE, null, null),
            new LibraryParameter("jahre", ParameterType.NUMBER, "5", null),
            new LibraryParameter("bis", ParameterType.DATE, "monatsende(-1)", null)),
            null, "SELECT :fund, :asOfDate, :jahre, :bis");

    @Test
    void sameNameReferenceFixedValueAndDefault() {
        Map<String, Object> base = Map.of("fundId", "F001", "asOfDate", LocalDate.of(2026, 10, 31));
        Map<String, Object> resolved = QueryArguments.resolve(query, Map.of("fund", ":fundId", "jahre", "3"), base,
                TODAY);
        assertThat(resolved).containsExactly(
                Map.entry("fund", "F001"),
                Map.entry("asOfDate", LocalDate.of(2026, 10, 31)),
                Map.entry("jahre", new BigDecimal("3")),
                Map.entry("bis", LocalDate.of(2026, 10, 31)));
    }

    @Test
    void missingValuesAreReportedTogether() {
        assertThatThrownBy(() -> QueryArguments.resolve(query, Map.of("fund", ":fundId"), Map.of(), TODAY))
                .hasMessage("Kein Wert für Parameter :fundId (zugeordnet zu :fund der Bibliotheks-Abfrage); "
                        + "Parameter :asOfDate der Bibliotheks-Abfrage hat keinen Wert");
    }

    @Test
    void checkAgainstPresentationParameters() {
        Map<String, ParameterType> parameters = Map.of("fundId", ParameterType.STRING, "asOfDate", ParameterType.STRING);
        assertThat(QueryArguments.check(query, Map.of("fund", ":fundid", "jahre", "x", "foo", "1"), parameters,
                false)).containsExactly(
                "'arguments': 'foo' ist kein Parameter der Bibliotheks-Abfrage; vorhanden: [fund, asOfDate, jahre, bis]",
                "'arguments.fund': ':fundid' ist kein definierter Parameter",
                "Parameter 'asOfDate' hat den Typ string, die Bibliotheks-Abfrage erwartet date",
                "'arguments.jahre': " + error(() -> ParameterType.NUMBER.parse("x")));
        assertThat(QueryArguments.check(query, Map.of(), Map.of(), false)).containsExactly(
                "Parameter :fund der Bibliotheks-Abfrage hat keinen Wert: in 'arguments' zuordnen oder einen "
                        + "gleichnamigen Parameter definieren",
                "Parameter :asOfDate der Bibliotheks-Abfrage hat keinen Wert: in 'arguments' zuordnen oder einen "
                        + "gleichnamigen Parameter definieren");
        // vervielfältigte Folien: Spalten kommen erst zur Laufzeit dazu
        assertThat(QueryArguments.check(query, Map.of("fund", ":fund_id"), Map.of(), true)).isEmpty();
    }

    private static String error(Runnable r) {
        try {
            r.run();
            return "";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }
}
