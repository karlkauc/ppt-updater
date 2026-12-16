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
        MainTest.copyTree(EXAMPLES.resolve("bibliothek"), dir.resolve("bibliothek"));
        datasources = Files.writeString(dir.resolve("datasources.json"), """
                { "datasources": [ { "id": "fondsdaten", "jdbcUrl": "jdbc:h2:mem:x" } ] }""");
    }

    private int execute(String... args) {
        return Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true)).execute(args);
    }

    @Test
    void listShowsAllQueriesWithTitleAndParameters() {
        int exit = execute("library", "list", "-d", datasources.toString());

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString())
                .containsPattern("bibliothek:fonds/kennzahlen +Kennzahlen eines Fonds \\(fundId, stichtag\\)")
                .containsPattern("bibliothek:wertentwicklung/seit-auflage +Wertentwicklung seit Auflage "
                        + "\\(fonds, bis\\)")
                .contains("27 Abfrage(n)");
    }

    @Test
    void listFiltersByTagAndText() {
        execute("library", "list", "-d", datasources.toString(), "--tag", "Anleihen");
        assertThat(out.toString()).contains("anleihen/aufteilung", "anleihen/kennzahlen", "2 Abfrage(n)").doesNotContain("fonds/");

        out.getBuffer().setLength(0);
        execute("library", "list", "-d", datasources.toString(), "--search", "sharpe");
        assertThat(out.toString()).contains("fonds/kennzahlen", "1 Abfrage(n)");
    }

    @Test
    void showPrintsDescriptionParametersAndSql() {
        int exit = execute("library", "show", "-d", datasources.toString(), "anleihen/aufteilung");

        assertThat(exit).isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).contains("bibliothek:anleihen/aufteilung", "Aufteilung des Anleihenteils",
                        "Datenquelle:   fondsdaten", "Parameter:", "SQL:", "WHERE fund_id = :fundId")
                .containsPattern("dimension +string = rating +rating, laufzeit oder waehrung");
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

        Files.writeString(dir.resolve("bibliothek/kaputt.sql"), "-- @title.de X\nSELECT :a\n");
        Files.writeString(dir.resolve("bibliothek/fremd.sql"),
                "-- @title.de Fremd\n-- @title.en Foreign\n-- @source andere\nSELECT 1\n");
        out.getBuffer().setLength(0);

        assertThat(execute("library", "check", "-d", datasources.toString())).isEqualTo(ExitCodes.NOT_RUN);
        assertThat(out.toString())
                .contains("[Fehler] bibliothek:kaputt: '@title.en' fehlt (Titel auf Englisch)")
                .contains("[Fehler] bibliothek:fremd: Datenquelle 'andere' ist nicht definiert")
                .contains("[Hinweis] bibliothek:fremd: Keine Beschreibung ('@desc.de', '@desc.en')");
    }

    @Test
    void checkNamesShadowedQueries() throws Exception {
        MainTest.copyTree(EXAMPLES.resolve("bibliothek"), dir.resolve("zentral"));
        Files.writeString(dir.resolve("bibliotheken.json"), """
                { "libraries": [ { "id": "lokal", "path": "bibliothek" },
                                 { "id": "firma", "path": "zentral", "readOnly": true } ] }""");

        assertThat(execute("library", "check", "-d", datasources.toString())).isEqualTo(ExitCodes.WARNINGS);
        assertThat(out.toString())
                .containsPattern("firma +.*zentral \\(schreibgeschützt\\)")
                .contains("[Hinweis] firma:fonds/kennzahlen wird von lokal:fonds/kennzahlen verdeckt"
                        + " (kurze Referenz 'fonds/kennzahlen')");
    }

    @Test
    void usagesListsBindingsOfPresentations() throws Exception {
        Path presentations = Files.createDirectories(dir.resolve("praesentationen"));
        Files.copy(EXAMPLES.resolve("monatsreport.json"), presentations.resolve("monatsreport.json"));

        assertThat(execute("library", "usages", "-d", datasources.toString(), "anleihen/aufteilung"))
                .isEqualTo(ExitCodes.OK);
        assertThat(out.toString()).containsPattern("monatsreport.json +Binding 'chart_anleihen_rating'")
                .containsPattern("monatsreport.json +Binding 'chart_anleihen_laufzeit'")
                .contains("bibliothek:anleihen/aufteilung: 2 Verwendung(en)");
    }
}
