package com.pptupdater.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Die eingecheckten Beispieldaten passen zum Generator und sind in sich stimmig. */
class ExampleDatabaseTest {

    private static final Path EXAMPLES = Path.of("..", "examples");
    private static final String HINT = "Beispieldaten neu erzeugen: ./gradlew :ppt-updater-core:exampleDatabase";

    @Test
    void committedDataMatchesGenerator() throws Exception {
        String file = Files.readString(EXAMPLES.resolve("beispiel-datenbank.sql"), StandardCharsets.UTF_8);
        assertThat(ExampleDatabase.section(file)).as(HINT).isEqualTo(ExampleDatabase.sql());
        assertThat(Files.readString(EXAMPLES.resolve("beispiel-jahresrenditen.csv"), StandardCharsets.UTF_8))
                .as(HINT).isEqualTo(ExampleDatabase.csv());
    }

    @Test
    void dataIsConsistent() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";INIT=RUNSCRIPT FROM '"
                + EXAMPLES.resolve("beispiel-datenbank.sql").toAbsolutePath().toString().replace('\\', '/') + "'";
        try (var con = DriverManager.getConnection(url); var st = con.createStatement()) {
            // ein Jahr täglicher Kurse für die Wertentwicklung (rund 255 Handelstage)
            var rs = st.executeQuery("SELECT COUNT(*) FROM fund_performance WHERE fund_id = 'F001'"
                    + " AND nav_date > DATE '2025-10-31' AND nav_date <= DATE '2026-10-31'");
            rs.next();
            assertThat(rs.getInt(1)).isBetween(250, 262);
            // Bestand ergibt 100 %, Top 10 stammen daraus
            rs = st.executeQuery("SELECT fund_id, SUM(weight) FROM fund_position GROUP BY fund_id");
            while (rs.next()) {
                assertThat(rs.getBigDecimal(2)).as(rs.getString(1)).isEqualByComparingTo("1");
            }
            rs = st.executeQuery("SELECT COUNT(*) FROM fund_holding h JOIN fund_position p ON p.fund_id = h.fund_id"
                    + " AND p.position = h.position AND p.weight = h.weight");
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(20);
            // Kennzahl seit Jahresbeginn = Performanceübersicht der Klasse A
            rs = st.executeQuery("SELECT k.value_ytd, r.r_ytd FROM fund_kpi k JOIN fund_period_return r"
                    + " ON r.fund_id = k.fund_id AND r.share_class = 'A' WHERE k.label = 'Wertentwicklung'");
            while (rs.next()) {
                assertThat(rs.getBigDecimal(1)).isEqualByComparingTo(rs.getBigDecimal(2));
            }
            // Warnfolie: Drawdown von F001 über 5 %
            rs = st.executeQuery("SELECT value_ytd FROM fund_kpi WHERE fund_id = 'F001' AND label = 'Max. Drawdown'");
            rs.next();
            assertThat(rs.getDouble(1)).isLessThan(-0.05);
        }
    }
}
