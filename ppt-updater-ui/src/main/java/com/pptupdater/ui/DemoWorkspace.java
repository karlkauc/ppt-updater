package com.pptupdater.ui;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.config.AppendConfig;
import com.pptupdater.core.config.ColorConfig;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.ConfigLoader;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.DataSourcesConfig;
import com.pptupdater.core.config.FileSource;
import com.pptupdater.core.config.InlineTable;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.config.SourceType;
import com.pptupdater.core.workspace.Workspace;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Legt ein Demo-Arbeitsverzeichnis an: Beispielvorlage mit Anhang ({@value #DISCLAIMER}), Präsentation
 * „Monatsreport Fonds“ mit Fondslogos und vier Datenquellen: {@code funddata} auf einer H2-Datenbank im Speicher, die
 * beim Verbinden mit Beispieldaten gefüllt wird, {@code risiko} als Excel-Export eines Risikosystems
 * ({@value #WORKBOOK}), {@code renditen} als CSV-Datei ({@value #CSV}) und {@code ziele} mit festen Werten.
 */
public final class DemoWorkspace {

    static final String RESOURCES = "/com/pptupdater/ui/demo/";
    static final String SCRIPT = "sample-database.sql";
    static final String WORKBOOK = "sample-risk.xlsx";
    static final String CSV = "sample-annual-returns.csv";
    static final String DISCLAIMER = "Disclaimer.pptx";
    /** Logos je Fonds; die Datenbank liefert Pfade relativ zur Präsentation ({@code logos/F001.svg}). */
    static final List<String> LOGOS = List.of("F001.svg", "F002.svg");
    /** Abfragen der Beispiel-Bibliothek ({@code examples/bibliothek}); DemoWorkspaceTest prüft die Liste. */
    static final List<String> LIBRARY = List.of(
            "bonds/breakdown.sql", "bonds/key-figures.sql", "funds/flows.sql", "funds/key-figures.sql",
            "funds/list.sql", "funds/master-data.sql", "funds/peer-group.sql", "funds/positions.sql",
            "funds/profile.sql", "funds/share-class-volume.sql", "funds/share-class.sql", "funds/share-classes.sql",
            "funds/status.sql", "holdings/asset-classes-history.sql", "holdings/asset-classes.sql",
            "holdings/sectors.sql", "holdings/top-positions.sql", "holdings/transactions.sql",
            "performance/comparison.sql", "performance/contributions.sql", "performance/monthly-returns.sql",
            "performance/one-year.sql", "performance/periods.sql", "performance/price-range.sql",
            "performance/since-inception.sql", "risk/risk-classes.sql", "risk/stress-tests.sql");
    /** Kennung der Demo-Präsentation im Arbeitsverzeichnis. */
    static final String PRESENTATION_ID = "monthly-report";
    /** Kennung der Excel-Demo (Risikobericht als Arbeitsmappe). */
    static final String EXCEL_PRESENTATION_ID = "risk-report-excel";
    /** Kennung der Word-Demo (Factsheet als Dokument). */
    static final String WORD_PRESENTATION_ID = "factsheet-word";

    private DemoWorkspace() {
    }

    public static Workspace create(Path dir) throws IOException {
        Workspace ws = Workspace.open(dir);
        Path template = copy("MonthlyReport_Template.pptx", ws.templatesDir().resolve("MonthlyReport_Template.pptx"));
        Path script = copy(SCRIPT, ws.root().resolve(SCRIPT));
        copy(WORKBOOK, ws.root().resolve(WORKBOOK));
        copy(CSV, ws.root().resolve(CSV));
        Path disclaimer = copy(DISCLAIMER, ws.templatesDir().resolve(DISCLAIMER));
        Path logos = Files.createDirectories(ws.presentationsDir().resolve("logos"));
        for (String logo : LOGOS) {
            copy("logos/" + logo, logos.resolve(logo));
        }
        // Abfrage-Bibliothek neben der datasources.json
        for (String query : LIBRARY) {
            Path target = ws.root().resolve(Workspace.LIBRARY_DIR).resolve(query);
            Files.createDirectories(target.getParent());
            copy(Workspace.LIBRARY_DIR + "/" + query, target);
        }
        // CI-Farben neben der datasources.json (Palette, Farben je Reihe und Kategorie)
        copy(ColorConfig.FILE_NAME, ws.root().resolve(ColorConfig.FILE_NAME));

        Path example = Files.createTempFile("monthly-report", ".json");
        try {
            copy("monthly-report.json", example);
            PresentationConfig c = new ConfigLoader().loadPresentation(example).config();
            ws.savePresentation(PRESENTATION_ID, new PresentationConfig(c.name(), ws.relativeTemplate(template),
                    c.output(), c.parameters(), c.bindings(), c.series(), c.locale(), c.checks(),
                    List.of(new AppendConfig(ws.relativeTemplate(disclaimer), null)),
                    c.properties(), c.markFinal(), c.protection(), c.colors(), demoDefaults(c.defaults())));
        } catch (ConfigException e) {
            throw new IOException(tr("Beispielkonfiguration fehlerhaft: %s", e.getMessage()), e);
        } finally {
            Files.deleteIfExists(example);
        }
        demo(ws, "RiskReport_Template.xlsx", "risk-report.json", EXCEL_PRESENTATION_ID);
        demo(ws, "Factsheet_Template.docx", "factsheet.json", WORD_PRESENTATION_ID);

        String scriptPath = script.toAbsolutePath().toString().replace('\\', '/');
        ws.saveDataSources(new DataSourcesConfig(List.of(demoSource("funddata", scriptPath),
                // relativ zum Arbeitsverzeichnis, damit es sich kopieren lässt
                DataSourceConfig.file("risk", "Demo: Excel export of the risk system", SourceType.EXCEL,
                        FileSource.of(WORKBOOK)),
                DataSourceConfig.file("returns", "Demo: CSV export of the annual returns", SourceType.CSV,
                        new FileSource(CSV, null, null, null, "annual_returns")),
                DataSourceConfig.inline("targets", "Demo: fixed target values per share class", demoTargets()))));
        return ws;
    }

    /** Kopiert eine Beispielvorlage mit ihrer Konfiguration ins Arbeitsverzeichnis (Excel- und Word-Demo). */
    private static void demo(Workspace ws, String templateName, String configName, String id) throws IOException {
        Path template = copy(templateName, ws.templatesDir().resolve(templateName));
        Path config = Files.createTempFile("demo", ".json");
        try {
            copy(configName, config);
            PresentationConfig c = new ConfigLoader().loadPresentation(config).config();
            ws.savePresentation(id, new PresentationConfig(c.name(), ws.relativeTemplate(template), c.output(),
                    c.parameters(), c.bindings(), c.series(), c.locale(), c.checks(), c.append(), c.properties(),
                    c.markFinal(), c.protection(), c.colors(), demoDefaults(c.defaults())));
        } catch (ConfigException e) {
            throw new IOException(tr("Beispielkonfiguration fehlerhaft: %s", e.getMessage()), e);
        } finally {
            Files.deleteIfExists(config);
        }
    }

    /**
     * Vorschlagswerte des Laufformulars: Stichtag der Beispieldaten und erster Fonds. Ohne sie wäre der Stichtag der
     * letzte Tag des Vormonats (für den es keine Beispieldaten gibt) und der Fonds leer.
     */
    static java.util.Map<String, String> demoDefaults(java.util.Map<String, String> configured) {
        java.util.Map<String, String> defaults = new java.util.LinkedHashMap<>();
        defaults.put("asOfDate", "31.10.2026");
        defaults.put("fundId", "F001");
        defaults.putAll(configured);
        return defaults;
    }

    /** Gleiche Werte wie die Quelle {@code targets} in {@code examples/datasources-demo.json}. */
    private static java.util.Map<String, InlineTable> demoTargets() {
        return java.util.Map.of("targets", new InlineTable(List.of("fund", "share_class", "target", "sri"), List.of(
                List.<Object>of("F001", "A", 0.06, 4), List.<Object>of("F001", "I", 0.065, 4),
                List.<Object>of("F001", "USD hedged", 0.055, 4), List.<Object>of("F002", "A", 0.02, 2))));
    }

    private static DataSourceConfig demoSource(String id, String script) {
        return new DataSourceConfig(id, "Demo: in-memory H2 with sample data",
                "jdbc:h2:mem:demo_" + id + ";INIT=RUNSCRIPT FROM '" + script + "'", null, null, null);
    }

    private static Path copy(String resource, Path target) throws IOException {
        try (InputStream in = DemoWorkspace.class.getResourceAsStream(RESOURCES + resource)) {
            if (in == null) {
                throw new IOException(tr("Demo-Datei fehlt im Programm: %s", resource));
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }
}
