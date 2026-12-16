package com.pptupdater.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.data.DataSources;
import com.pptupdater.core.data.QueryResult;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Die Beispiel-Mappe der Demo enthält dieselben Risikodaten wie die Beispieldatenbank. */
class ExampleWorkbookTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final String QUERY = "SELECT fund_id, as_of, risk_class, share FROM risk_allocation"
            + " ORDER BY fund_id, share DESC";

    @Test
    void demoExcelSourceMatchesExampleDatabase() throws Exception {
        var config = new ConfigLoader().loadDataSources(EXAMPLES.resolve("datasources-demo.json"));
        QueryResult excel;
        try (DataSources sources = new DataSources(config)) {
            excel = sources.query("risiko", QUERY, Map.of());
        }
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";INIT=RUNSCRIPT FROM '"
                + EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString().replace('\\', '/') + "'";
        List<List<Object>> database = new ArrayList<>();
        try (var con = DriverManager.getConnection(url); var rs = con.createStatement().executeQuery(QUERY)) {
            while (rs.next()) {
                database.add(List.of(rs.getString(1), rs.getObject(2, java.time.LocalDate.class), rs.getString(3),
                        rs.getBigDecimal(4)));
            }
        }
        assertThat(excel.rowCount()).isEqualTo(database.size()).isEqualTo(ExampleWorkbook.ROWS.size());
        for (int i = 0; i < database.size(); i++) {
            List<Object> e = excel.rows().get(i);
            List<Object> d = database.get(i);
            assertThat(e.subList(0, 3)).as("Zeile %d", i + 1).isEqualTo(d.subList(0, 3));
            assertThat((java.math.BigDecimal) e.get(3)).as("Zeile %d", i + 1)
                    .isEqualByComparingTo((java.math.BigDecimal) d.get(3));
        }
    }

    @Test
    void stressScenariosComeFromSecondExcelTable() throws Exception {
        var config = new ConfigLoader().loadDataSources(EXAMPLES.resolve("datasources-demo.json"));
        String query = "SELECT fund_id, scenario, pnl FROM stress_scenario ORDER BY fund_id, sort_order";
        QueryResult excel;
        try (DataSources sources = new DataSources(config)) {
            excel = sources.query("risiko", query, Map.of());
        }
        assertThat(excel.rowCount()).isEqualTo(ExampleWorkbook.STRESS.size());
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";INIT=RUNSCRIPT FROM '"
                + EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString().replace('\\', '/') + "'";
        try (var con = DriverManager.getConnection(url); var rs = con.createStatement().executeQuery(query)) {
            for (int i = 0; rs.next(); i++) {
                assertThat(excel.rows().get(i).get(1)).isEqualTo(rs.getString(2));
                assertThat((java.math.BigDecimal) excel.rows().get(i).get(2)).isEqualByComparingTo(rs.getBigDecimal(3));
            }
        }
    }

    @Test
    void committedWorkbookMatchesGenerator() throws Exception {
        // über einen Stream lesen: mit einer Datei öffnet POI sie zum Schreiben und speichert sie beim Schließen neu
        try (var generated = ExampleWorkbook.create();
             var in = java.nio.file.Files.newInputStream(EXAMPLES.resolve("beispiel-risiko.xlsx"));
             var committed = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
            var formatter = new org.apache.poi.ss.usermodel.DataFormatter();
            List<String> expected = new ArrayList<>();
            List<String> actual = new ArrayList<>();
            generated.getSheetAt(0).forEach(r -> r.forEach(c -> expected.add(formatter.formatCellValue(c))));
            committed.getSheetAt(0).forEach(r -> r.forEach(c -> actual.add(formatter.formatCellValue(c))));
            assertThat(actual).as("examples/beispiel-risiko.xlsx neu erzeugen: ./gradlew exampleWorkbook")
                    .isEqualTo(expected);
            assertThat(committed.getSheetAt(0).getTables()).extracting(t -> t.getName())
                    .containsExactly(ExampleWorkbook.TABLE);
        }
    }
}
