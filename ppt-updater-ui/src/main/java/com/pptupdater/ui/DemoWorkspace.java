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
 * „Monatsreport Fonds“ mit Fondslogos und vier Datenquellen: {@code fondsdaten} auf einer H2-Datenbank im Speicher, die
 * beim Verbinden mit Beispieldaten gefüllt wird, {@code risiko} als Excel-Export eines Risikosystems
 * ({@value #WORKBOOK}), {@code renditen} als CSV-Datei ({@value #CSV}) und {@code ziele} mit festen Werten.
 */
public final class DemoWorkspace {

    static final String RESOURCES = "/com/pptupdater/ui/demo/";
    static final String SCRIPT = "beispiel-datenbank.sql";
    static final String WORKBOOK = "beispiel-risiko.xlsx";
    static final String CSV = "beispiel-jahresrenditen.csv";
    static final String DISCLAIMER = "Disclaimer.pptx";
    /** Logos je Fonds; die Datenbank liefert Pfade relativ zur Präsentation ({@code logos/F001.svg}). */
    static final List<String> LOGOS = List.of("F001.svg", "F002.svg");
    /** Abfragen der Beispiel-Bibliothek ({@code examples/bibliothek}); DemoWorkspaceTest prüft die Liste. */
    static final List<String> LIBRARY = List.of(
            "anleihen/aufteilung.sql", "anleihen/kennzahlen.sql", "bestand/anlageklassen-verlauf.sql",
            "bestand/anlageklassen.sql", "bestand/groesste-positionen.sql", "bestand/sektoren.sql",
            "bestand/transaktionen.sql", "fonds/anteilsklasse.sql", "fonds/anteilsklassen.sql", "fonds/kennzahlen.sql",
            "fonds/liste.sql", "fonds/mittelfluss.sql", "fonds/peergroup.sql", "fonds/positionen.sql",
            "fonds/profil.sql", "fonds/stammdaten.sql", "fonds/status.sql",
            "fonds/volumen-anteilsklassen.sql", "risiko/risikoklassen.sql", "risiko/stresstests.sql",
            "wertentwicklung/beitraege.sql", "wertentwicklung/ein-jahr.sql", "wertentwicklung/kursspanne.sql",
            "wertentwicklung/monatsrenditen.sql", "wertentwicklung/seit-auflage.sql",
            "wertentwicklung/vergleich.sql", "wertentwicklung/zeitraeume.sql");
    /** Kennung der Demo-Präsentation im Arbeitsverzeichnis. */
    static final String PRESENTATION_ID = "monatsreport-fonds";
    /** Kennung der Excel-Demo (Risikobericht als Arbeitsmappe). */
    static final String EXCEL_PRESENTATION_ID = "risikobericht-excel";
    /** Kennung der Word-Demo (Factsheet als Dokument). */
    static final String WORD_PRESENTATION_ID = "factsheet-word";

    private DemoWorkspace() {
    }

    public static Workspace create(Path dir) throws IOException {
        Workspace ws = Workspace.open(dir);
        Path template = copy("Monatsreport_Template.pptx", ws.templatesDir().resolve("Monatsreport_Template.pptx"));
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

        Path example = Files.createTempFile("monatsreport", ".json");
        try {
            copy("monatsreport.json", example);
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
        demo(ws, "Risikobericht_Template.xlsx", "risikobericht.json", EXCEL_PRESENTATION_ID);
        demo(ws, "Factsheet_Template.docx", "factsheet.json", WORD_PRESENTATION_ID);

        String scriptPath = script.toAbsolutePath().toString().replace('\\', '/');
        ws.saveDataSources(new DataSourcesConfig(List.of(demoSource("fondsdaten", scriptPath),
                // relativ zum Arbeitsverzeichnis, damit es sich kopieren lässt
                DataSourceConfig.file("risiko", "Demo: Excel-Export des Risikosystems", SourceType.EXCEL,
                        FileSource.of(WORKBOOK)),
                DataSourceConfig.file("renditen", "Demo: CSV-Export der Jahresrenditen", SourceType.CSV,
                        new FileSource(CSV, null, null, null, "jahresrenditen")),
                DataSourceConfig.inline("ziele", "Demo: feste Zielwerte je Anteilsklasse", demoTargets()))));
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
        defaults.put("stichtag", "31.10.2026");
        defaults.put("fundId", "F001");
        defaults.putAll(configured);
        return defaults;
    }

    /** Gleiche Werte wie die Quelle {@code ziele} in {@code examples/datasources-demo.json}. */
    private static java.util.Map<String, InlineTable> demoTargets() {
        return java.util.Map.of("ziele", new InlineTable(List.of("fonds", "klasse", "ziel", "sri"), List.of(
                List.<Object>of("F001", "A", 0.06, 4), List.<Object>of("F001", "I", 0.065, 4),
                List.<Object>of("F001", "USD hedged", 0.055, 4), List.<Object>of("F002", "A", 0.02, 2))));
    }

    private static DataSourceConfig demoSource(String id, String script) {
        return new DataSourceConfig(id, "Demo: H2 im Speicher mit Beispieldaten",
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
