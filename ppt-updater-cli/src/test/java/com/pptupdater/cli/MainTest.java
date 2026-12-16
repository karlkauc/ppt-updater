package com.pptupdater.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Kommandozeile gegen Beispielkonfiguration, Beispielvorlage und Demo-Datenbank (H2). */
class MainTest {

    private static final Path EXAMPLES = Path.of(System.getProperty("examples.dir", "../examples"));

    @TempDir
    Path dir;

    private Path config;
    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    @BeforeEach
    void copyExamples() throws Exception {
        config = Files.copy(EXAMPLES.resolve("monthly-report.json"), dir.resolve("monthly-report.json"));
        Files.copy(EXAMPLES.resolve("MonthlyReport_Template.pptx"), dir.resolve("MonthlyReport_Template.pptx"));
        Files.copy(EXAMPLES.resolve("Disclaimer.pptx"), dir.resolve("Disclaimer.pptx"));
        copyTree(EXAMPLES.resolve("library"), dir.resolve("library"));
        Path logos = Files.createDirectories(dir.resolve("logos"));
        for (String logo : java.util.List.of("F001.svg", "F002.svg")) {
            Files.copy(EXAMPLES.resolve("logos").resolve(logo), logos.resolve(logo));
        }
        String script = EXAMPLES.resolve("sample-database.sql").toAbsolutePath().toString().replace('\\', '/');
        Files.writeString(dir.resolve("datasources.json"), """
                { "datasources": [
                  { "id": "funddata", "jdbcUrl": "jdbc:h2:mem:f;INIT=RUNSCRIPT FROM '%1$s'" },
                  { "id": "risk", "jdbcUrl": "jdbc:h2:mem:r;INIT=RUNSCRIPT FROM '%1$s'" },
                  { "id": "returns", "jdbcUrl": "jdbc:h2:mem:c;INIT=RUNSCRIPT FROM '%1$s'" },
                  { "id": "targets", "jdbcUrl": "jdbc:h2:mem:z;INIT=RUNSCRIPT FROM '%1$s'" }
                ] }""".formatted(script));
    }

    private int execute(String... args) {
        return Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true)).execute(args);
    }

    @Test
    void runCreatesPresentationAndReportsWarnings() {
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "-p", "fundId=F001");

        assertThat(err.toString()).isEmpty();
        assertThat(exit).isEqualTo(ExitCodes.WARNINGS);
        assertThat(dir.resolve("MonthlyReport_F001_2026-10-31.pptx")).isNotEmptyFile();
        assertThat(dir.resolve("MonthlyReport_F001_2026-10-31.report.json")).isNotEmptyFile();
        assertThat(out.toString())
                .contains("Fund Monthly Report – Warnung")
                .contains("73 OK, 3 Warnung, 0 Fehler, 1 übersprungen")
                .contains("Vorlage hat 2 Datenzeile(n), Abfrage lieferte 4; 2 Zeile(n) ergänzt")
                .contains("Protokoll: ");
    }

    @Test
    void runWritesToOutputDirAndPrintsJson() throws Exception {
        // F002 hat genau so viele Kennzahlen wie die Vorlage Zeilen: keine Warnung
        Path target = dir.resolve("output");
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=2026-10-31", "-p", "fundId=F002",
                "-o", target.toString(), "--json");

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(target.resolve("MonthlyReport_F002_2026-10-31.pptx")).exists();
        var json = new ObjectMapper().readTree(out.toString());
        assertThat(json.get("status").asText()).isEqualTo("OK");
        // ein Ergebnis je Binding und Folienkopie (Folgefolie der Positionen, eine Folie je Anteilsklasse)
        assertThat(json.get("bindings")).hasSize(60);
    }

    @Test
    void writesExcelReportOnRequest() {
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "-p", "fundId=F001",
                "--excel");
        assertThat(exit).isEqualTo(ExitCodes.WARNINGS);
        assertThat(dir.resolve("MonthlyReport_F001_2026-10-31.report.xlsx")).isNotEmptyFile();
        assertThat(out.toString()).contains("Excel-Protokoll: ");
    }

    @Test
    void runsSeriesForAllFunds() {
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "--series");
        assertThat(exit).isEqualTo(ExitCodes.WARNINGS);
        assertThat(out.toString()).contains("Serienlauf über fundId: 2 Wert(e) – Warnung")
                .containsPattern("\\[Warnung] +F001 +MonthlyReport_F001_2026-10-31.pptx")
                .containsPattern("\\[OK] +F002 +MonthlyReport_F002_2026-10-31.pptx")
                .contains("Gesamt: 1 OK, 1 Warnung, 0 Fehler");
        assertThat(err.toString()).contains("Lauf 2 von 2: F002");
        assertThat(dir.resolve("MonthlyReport_F002_2026-10-31.pptx")).exists();
    }

    @Test
    void runsSeriesForGivenValues() {
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "--series-values", "F002");
        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("Serienlauf über fundId: 1 Wert(e) – OK");
        assertThat(dir.resolve("MonthlyReport_F001_2026-10-31.pptx")).doesNotExist();
    }

    @Test
    void bindingErrorGivesExitCode2() throws Exception {
        // Fehler in einer Abfrage der Bibliothek (txt_fund_name nutzt funds/master-data)
        Path query = dir.resolve("library/funds/master-data.sql");
        Files.writeString(query, Files.readString(query).replace("SELECT fund_name, currency", "SELECT fund_nam"));
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "-p", "fundId=F001");

        assertThat(exit).isEqualTo(ExitCodes.BINDING_ERRORS);
        assertThat(out.toString()).contains("[Fehler]", "txt_fund_name", "Abfrage fehlgeschlagen");
    }

    @Test
    void invalidParametersGiveExitCode3() {
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=morgen");

        assertThat(exit).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Lauf nicht möglich:",
                "  - Parameter 'asOfDate': 'morgen' ist kein gültiges Datum",
                "  - Parameter 'fundId' fehlt");
        assertThat(dir.resolve("MonthlyReport_F001_2026-10-31.pptx")).doesNotExist();
    }

    @Test
    void brokenConfigurationGivesExitCode3() throws Exception {
        Files.writeString(config, "{ \"name\": \"x\", \"querry\": 1 }");
        assertThat(execute("run", "-c", config.toString())).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Konfiguration fehlerhaft", "Unbekanntes Feld 'querry'");
    }

    @Test
    void validateChecksShapesInTemplate() throws Exception {
        assertThat(execute("validate", "-c", config.toString())).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).startsWith("Konfiguration gültig");

        Files.writeString(config, Files.readString(config).replace("\"chart_risk\"", "\"chart_riks\""));
        assertThat(execute("validate", "-c", config.toString())).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Binding 'chart_riks': Shape nicht in der Vorlage gefunden");
    }

    @Test
    void validateWithQueriesRunsBindingsWithoutWriting() throws Exception {
        int exit = execute("validate", "-c", config.toString(), "--queries", "-p", "asOfDate=31.10.2026",
                "-p", "fundId=F001");

        assertThat(err.toString()).isEmpty();
        assertThat(exit).isEqualTo(ExitCodes.WARNINGS);
        assertThat(out.toString())
                .contains("Probelauf (es wurde nichts geschrieben)")
                .contains("73 OK, 3 Warnung, 0 Fehler, 1 übersprungen");
        try (var files = Files.list(dir)) {
            assertThat(files.map(f -> f.getFileName().toString())).doesNotContain(
                    "MonthlyReport_F001_2026-10-31.pptx", "MonthlyReport_F001_2026-10-31.report.json");
        }
    }

    @Test
    void validateWithQueriesNeedsParameters() {
        assertThat(execute("validate", "-c", config.toString(), "--queries")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Probelauf nicht möglich").contains("Parameter 'asOfDate' fehlt");
    }

    @Test
    void runAcceptsRelativeReportingDate() {
        // feste Uhr: die Beispieldaten enden am 31.10.2026, „heute“ darf den Test nicht brechen
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-11-15T10:00:00Z"), java.time.ZoneOffset.UTC);
        int exit = Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true), clock)
                .execute("run", "-c", config.toString(), "-p", "asOfDate=endOfMonth(-1)", "-p", "fundId=F001");

        assertThat(exit).isIn(ExitCodes.OK, ExitCodes.WARNINGS);
        assertThat(out.toString()).contains("asOfDate=endOfMonth(-1) = 31.10.2026");
    }

    @Test
    void testConnectionChecksAllOrSelectedSources() throws Exception {
        Path ds = dir.resolve("datasources.json");
        assertThat(execute("test-connection", "-d", ds.toString())).isEqualTo(ExitCodes.OK);
        assertThat(out.toString())
                .containsPattern("\\[OK\\] +funddata +Verbunden: H2 ")
                .containsPattern("\\[OK\\] +risk +Verbunden: H2 ")
                .contains("4 von 4 Datenquelle(n) erreichbar");

        assertThat(execute("test-connection", "-d", ds.toString(), "gibt-es-nicht")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Datenquelle 'gibt-es-nicht' ist nicht definiert");

        Files.writeString(ds, """
                { "datasources": [ { "id": "kaputt", "jdbcUrl": "jdbc:unbekannt://x" } ] }""");
        assertThat(execute("test-connection", "-d", ds.toString())).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(out.toString()).containsPattern("\\[Fehler\\] +kaputt +Verbindung zu Datenquelle 'kaputt'"
                + " fehlgeschlagen: Kein JDBC-Treiber");
    }

    @Test
    void findsLogFileOption() {
        assertThat(Main.logFile(new String[] {"run", "--log-file", "a.log"})).isEqualTo("a.log");
        assertThat(Main.logFile(new String[] {"run", "--log-file=b.log"})).isEqualTo("b.log");
        assertThat(Main.logFile(new String[] {"run", "-v"})).isNull();
        // Option wird von den Befehlen akzeptiert
        assertThat(execute("validate", "-c", config.toString(), "--log-file", dir.resolve("x.log").toString()))
                .isEqualTo(ExitCodes.OK);
    }

    @Test
    void runWritesPdfWhenLibreOfficeIsInstalled() {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                com.pptupdater.core.pdf.PdfConverter.find(System::getenv).isPresent(), "LibreOffice nicht installiert");
        int exit = execute("run", "-c", config.toString(), "-p", "asOfDate=31.10.2026", "-p", "fundId=F002", "--pdf");

        assertThat(err.toString()).isEmpty();
        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(dir.resolve("MonthlyReport_F002_2026-10-31.pdf")).isNotEmptyFile();
        assertThat(out.toString()).contains("PDF: ");
    }

    @Test
    void shapesListsNamedShapesWithBindings() {
        assertThat(execute("shapes", "-c", config.toString())).isEqualTo(ExitCodes.OK);
        assertThat(out.toString())
                .containsPattern("1 +Text +txt_fund_name +text")
                .containsPattern("2 +Tabelle +tbl_key_figures +table")
                .containsPattern("2 +Text +txt_comment +text \\(manuell\\)")
                .containsPattern("3 +Chart +chart_performance +chart")
                .containsPattern("1 +Text +txt_note +-");
    }

    @Test
    void shapesWorksWithTemplateOnly() {
        assertThat(execute("shapes", "-t", dir.resolve("MonthlyReport_Template.pptx").toString()))
                .isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("chart_risk").doesNotContain("Binding");
    }

    @Test
    void usageErrorsGiveExitCode3() {
        assertThat(execute()).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(execute("run", "--gibt-es-nicht")).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(execute("--version")).isEqualTo(ExitCodes.OK);
    }

    /** Kopiert einen Ordner samt Unterordnern (z. B. die Abfrage-Bibliothek). */
    static void copyTree(Path from, Path to) throws java.io.IOException {
        try (var files = Files.walk(from)) {
            for (Path f : files.toList()) {
                Path target = to.resolve(from.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(f, target);
                }
            }
        }
    }
}
