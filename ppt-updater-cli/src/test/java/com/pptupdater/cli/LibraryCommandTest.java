package com.pptupdater.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LibraryCommandTest {

    private static final Path EXAMPLES = Path.of(System.getProperty("examples.dir", "../examples"));

    @TempDir
    Path dir;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();
    private Path datasources;

    @BeforeEach
    void setUp() throws Exception {
        MainTest.copyTree(EXAMPLES.resolve("library"), dir.resolve("library"));
        datasources = Files.writeString(dir.resolve("datasources.json"), """
                { "datasources": [ { "id": "funddata", "jdbcUrl": "jdbc:h2:mem:x" } ] }""");
    }

    private int execute(String... args) {
        return Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true)).execute(args);
    }

    @Test
    void listShowsAllQueriesWithTitleAndParameters() {
        int exit = execute("library", "list", "-d", datasources.toString());

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString())
                .containsPattern("library:funds/key-figures +Kennzahlen eines Fonds \\(fundId, asOfDate\\)")
                .containsPattern("library:performance/since-inception +Wertentwicklung seit Auflage "
                        + "\\(fund, until\\)")
                .contains("27 Abfrage(n)");
    }

    @Test
    void listFiltersByTagAndText() {
        execute("library", "list", "-d", datasources.toString(), "--tag", "Bonds");
        assertThat(out.toString()).contains("bonds/breakdown", "bonds/key-figures", "2 Abfrage(n)").doesNotContain("fund/");

        out.getBuffer().setLength(0);
        execute("library", "list", "-d", datasources.toString(), "--search", "sharpe");
        assertThat(out.toString()).contains("funds/key-figures", "1 Abfrage(n)");
    }

    @Test
    void showPrintsDescriptionParametersAndSql() {
        int exit = execute("library", "show", "-d", datasources.toString(), "bonds/breakdown");

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("library:bonds/breakdown", "Aufteilung des Anleihenteils",
                        "Datenquelle:   funddata", "Parameter:", "SQL:", "WHERE fund_id = :fundId")
                .containsPattern("dimension +string = rating +rating, maturity oder currency");
    }

    @Test
    void showUnknownQueryGivesExitCode3() {
        assertThat(execute("library", "show", "-d", datasources.toString(), "gibtsnicht"))
                .isEqualTo(ExitCodes.NOT_RUN);
        assertThat(err.toString()).contains("Abfrage 'gibtsnicht' nicht in der Bibliothek gefunden");
    }

    @Test
    void checkReportsErrorsAndNotes() throws Exception {
        assertThat(execute("library", "check", "-d", datasources.toString())).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("27 Abfrage(n), 0 Fehler, 0 Hinweis(e)");

        Files.writeString(dir.resolve("library/kaputt.sql"), "-- @title.de X\nSELECT :a\n");
        Files.writeString(dir.resolve("library/fremd.sql"),
                "-- @title.de Fremd\n-- @title.en Foreign\n-- @source andere\nSELECT 1\n");
        out.getBuffer().setLength(0);

        assertThat(execute("library", "check", "-d", datasources.toString())).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(out.toString())
                .contains("[Fehler] library:kaputt: '@title.en' fehlt (Titel auf Englisch)")
                .contains("[Fehler] library:fremd: Datenquelle 'andere' ist nicht definiert")
                .contains("[Hinweis] library:fremd: Keine Beschreibung ('@desc.de', '@desc.en')");
    }

    @Test
    void checkNamesShadowedQueries() throws Exception {
        MainTest.copyTree(EXAMPLES.resolve("library"), dir.resolve("zentral"));
        Files.writeString(dir.resolve("libraries.json"), """
                { "libraries": [ { "id": "lokal", "path": "library" },
                                 { "id": "firma", "path": "zentral", "readOnly": true } ] }""");

        assertThat(execute("library", "check", "-d", datasources.toString())).isEqualTo(ExitCodes.WARNINGS);
        assertThat(out.toString())
                .containsPattern("firma +.*zentral \\(schreibgeschützt\\)")
                .contains("[Hinweis] firma:funds/key-figures wird von lokal:funds/key-figures verdeckt"
                        + " (kurze Referenz 'funds/key-figures')");
    }

    @Test
    void usagesListsBindingsOfPresentations() throws Exception {
        Path presentations = Files.createDirectories(dir.resolve("presentations"));
        Files.copy(EXAMPLES.resolve("monthly-report.json"), presentations.resolve("monthly-report.json"));

        assertThat(execute("library", "usages", "-d", datasources.toString(), "bonds/breakdown"))
                .isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).containsPattern("monthly-report.json +Binding 'chart_bond_rating'")
                .containsPattern("monthly-report.json +Binding 'chart_bond_maturity'")
                .contains("library:bonds/breakdown: 2 Verwendung(en)");
    }
}
