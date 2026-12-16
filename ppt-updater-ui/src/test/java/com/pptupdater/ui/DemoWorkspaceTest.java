package com.pptupdater.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunRequest;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DemoWorkspaceTest {

    @TempDir
    Path dir;

    @Test
    void demoWorkspaceRunsOutOfTheBox() throws Exception {
        var ws = DemoWorkspace.create(dir.resolve("demo"));

        assertThat(ws.presentations()).allSatisfy(e -> assertThat(e.isValid()).as(e.id()).isTrue())
                .extracting(e -> e.displayName())
                .containsExactly("Monatsreport Fonds", "Risikobericht Fonds (Excel)", "Steckbrief Fonds (Word)");
        var result = new PptUpdater().run(new RunRequest(ws.loadPresentation("monatsreport-fonds"),
                ws.loadDataSources(), Map.of("stichtag", "31.10.2026", "fundId", "F001"), ws.outputDir()));

        assertThat(result.report().status()).isEqualTo(BindingStatus.WARNING);
        assertThat(result.report().count(BindingStatus.ERROR)).isZero();
        assertThat(result.output()).exists().hasParent(ws.outputDir());

        var excel = new PptUpdater().run(new RunRequest(ws.loadPresentation(DemoWorkspace.EXCEL_PRESENTATION_ID),
                ws.loadDataSources(), Map.of("stichtag", "31.10.2026", "fundId", "F001"), ws.outputDir()));
        assertThat(excel.report().count(BindingStatus.ERROR)).isZero();
        assertThat(excel.output()).exists().hasFileName("Risikobericht_F001_2026-10-31.xlsx");

        var word = new PptUpdater().run(new RunRequest(ws.loadPresentation(DemoWorkspace.WORD_PRESENTATION_ID),
                ws.loadDataSources(), Map.of("stichtag", "31.10.2026", "fundId", "F001"), ws.outputDir()));
        assertThat(word.report().count(BindingStatus.ERROR)).isZero();
        assertThat(word.output()).exists().hasFileName("Factsheet_F001_2026-10-31.docx");
    }

    @Test
    void copiesTheWholeExampleLibrary() throws Exception {
        Path examples = Path.of(System.getProperty("examples.dir", "../examples")).resolve("bibliothek");
        java.util.List<String> files;
        try (var walk = java.nio.file.Files.walk(examples)) {
            files = walk.filter(java.nio.file.Files::isRegularFile)
                    .map(f -> examples.relativize(f).toString().replace('\\', '/')).sorted().toList();
        }
        assertThat(DemoWorkspace.LIBRARY).as("DemoWorkspace.LIBRARY passt zu examples/bibliothek")
                .isEqualTo(files);

        var ws = DemoWorkspace.create(dir.resolve("demo"));
        var library = ws.loadDataSources().library();
        assertThat(library.problems()).isEmpty();
        assertThat(library.all()).hasSize(files.size());
    }

    @Test
    void riskDataComesFromExcelWorkbookInTheWorkspace() throws Exception {
        var ws = DemoWorkspace.create(dir.resolve("demo"));
        var risiko = ws.loadDataSources().find("risiko").orElseThrow();
        assertThat(risiko.effectiveType()).isEqualTo(com.pptupdater.core.config.SourceType.EXCEL);
        assertThat(risiko.file().path()).as("relativ, damit sich das Verzeichnis kopieren lässt")
                .isEqualTo("beispiel-risiko.xlsx");
        assertThat(ws.root().resolve("beispiel-risiko.xlsx")).exists();

        var result = new PptUpdater().run(new RunRequest(ws.loadPresentation("monatsreport-fonds"),
                ws.loadDataSources(), Map.of("stichtag", "31.10.2026", "fundId", "F001"), ws.outputDir()));
        assertThat(result.report().bindings()).filteredOn(b -> b.shape().equals("chart_risiko")).singleElement()
                .satisfies(b -> {
                    assertThat(b.status()).isEqualTo(BindingStatus.OK);
                    assertThat(b.rows()).isEqualTo(6);
                });
    }

    @Test
    void demoRunsWithItsDefaultValuesAlone() throws Exception {
        var ws = DemoWorkspace.create(dir.resolve("demo"));
        assertThat(ws.loadPresentation(DemoWorkspace.PRESENTATION_ID).config().defaults())
                .containsExactly(Map.entry("stichtag", "31.10.2026"), Map.entry("fundId", "F001"));

        var result = new PptUpdater().run(new RunRequest(ws.loadPresentation(DemoWorkspace.PRESENTATION_ID),
                ws.loadDataSources(), Map.of(), ws.outputDir()));

        assertThat(result.report().count(BindingStatus.ERROR)).isZero();
        assertThat(result.output().getFileName()).hasToString("Monatsreport_F001_2026-10-31.pptx");
    }

    @Test
    void clearLastParametersRestoresDefaults() throws Exception {
        var prefs = UiTestSupport.freshPreferences();
        try {
            var settings = new AppSettings(prefs);
            settings.setLastParameter(DemoWorkspace.PRESENTATION_ID, "fundId", "1");
            settings.setLastParameter("andere", "fundId", "F002");

            settings.clearLastParameters(DemoWorkspace.PRESENTATION_ID);
            settings.clearLastParameters("unbekannt");

            assertThat(settings.lastParameter(DemoWorkspace.PRESENTATION_ID, "fundId")).isEmpty();
            assertThat(settings.lastParameter("andere", "fundId")).contains("F002");
        } finally {
            prefs.removeNode();
        }
    }
}
