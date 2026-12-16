package com.pptupdater.docs;

import com.pptupdater.cli.Main;
import com.pptupdater.core.i18n.I18n;
import com.pptupdater.core.PptUpdater;
import com.pptupdater.core.run.RunEnvironment;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Erzeugt die HTML-Dokumentation aus den Quellen {@code docs/src/de.html} und {@code docs/src/en.html}
 * (Handbuch) sowie {@code docs/src/it-de.html} und {@code docs/src/it-en.html} (IT-Handbuch).
 *
 * <p>Die Quellen enthalten den beschreibenden Text. Alles, was sich aus dem Programm ableiten lässt,
 * setzt der Generator ein, indem er die Demo tatsächlich ausführt:
 * <ul>
 *   <li>{@code <!--@snippet name-->}: Ausgabe eines Kommandozeilenaufrufs (Hilfe, Lauf, Protokoll …)</li>
 *   <li>{@code <!--@file name-->}: Inhalt einer Beispieldatei aus {@code examples/}</li>
 *   <li>{@code <!--@version-->}: Version der App</li>
 * </ul>
 * Screenshots der Folien vor und nach dem Lauf rendert LibreOffice Impress ({@code soffice}).
 *
 * <p>Aufruf: {@code ./gradlew docs}. Ein Test prüft, dass die eingecheckte Dokumentation aktuell ist.
 */
public final class DocsGenerator {

    public static final List<String> LANGUAGES = List.of("de", "en");
    /** Präfixe der Seiten je Sprache: Handbuch ({@code de.html}) und IT-Handbuch ({@code it-de.html}). */
    public static final List<String> PAGES = List.of("", "it-");

    private static final Pattern MARKER = Pattern.compile("<!--@(snippet|file|version)(?:\\s+([\\w.-]+))?\\s*-->");
    private static final String STICHTAG = "31.10.2026";
    private static final String FUND = "F001";

    private DocsGenerator() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "warn");
        Path root = Path.of(".");
        Path uiScreenshots = null;
        boolean images = true;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--root" -> root = Path.of(args[++i]);
                case "--no-images" -> images = false;
                case "--ui-screenshots" -> uiScreenshots = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("Unbekanntes Argument: " + args[i]);
            }
        }
        root = root.toAbsolutePath().normalize();
        Path work = Files.createTempDirectory("ppt-updater-docs");
        try {
            Map<String, Map<String, String>> snippets = snippets(root, work);
            for (var page : html(root, snippets).entrySet()) {
                Files.writeString(root.resolve("docs").resolve(page.getKey()), page.getValue(), StandardCharsets.UTF_8);
                System.out.println("Geschrieben: docs/" + page.getKey());
            }
            if (images) {
                screenshots(root, work);
                if (uiScreenshots != null) {
                    copyUiScreenshots(uiScreenshots, root.resolve("docs/images"));
                }
            }
        } finally {
            deleteRecursively(work);
        }
    }

    /** Erzeugt die HTML-Seiten (ohne Screenshots), z. B. für die Aktualitätsprüfung. */
    public static Map<String, String> generateHtml(Path root) throws Exception {
        Path work = Files.createTempDirectory("ppt-updater-docs");
        try {
            return html(root, snippets(root, work));
        } finally {
            deleteRecursively(work);
        }
    }

    // --- HTML ---------------------------------------------------------------------------------

    private static Map<String, String> html(Path root, Map<String, Map<String, String>> snippets)
            throws IOException {
        Map<String, String> pages = new LinkedHashMap<>();
        for (String prefix : PAGES) {
            for (String lang : LANGUAGES) {
                String name = prefix + lang + ".html";
                String template = Files.readString(root.resolve("docs/src/" + name), StandardCharsets.UTF_8);
                pages.put(name, fill(template, root, snippets.get(lang), "docs/src/" + name));
            }
        }
        return pages;
    }

    static String fill(String template, Path root, Map<String, String> snippets, String sourceName)
            throws IOException {
        Matcher m = MARKER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String replacement = switch (m.group(1)) {
                case "version" -> PptUpdater.VERSION;
                case "snippet" -> {
                    String text = snippets.get(m.group(2));
                    if (text == null) {
                        throw new IllegalArgumentException(sourceName + ": unbekanntes Snippet '" + m.group(2)
                                + "'; vorhanden: " + snippets.keySet());
                    }
                    yield "<pre class=\"terminal\"><code>" + escape(text) + "</code></pre>";
                }
                case "file" -> {
                    Path file = root.resolve("examples").resolve(m.group(2));
                    yield "<pre class=\"code\"><code>" + escape(normalizeNewlines(
                            Files.readString(file, StandardCharsets.UTF_8)).strip()) + "</code></pre>";
                }
                default -> throw new IllegalStateException(m.group(1));
            };
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return "<!-- Generiert aus " + sourceName + " mit ./gradlew docs – nicht direkt bearbeiten -->\n"
                + normalizeNewlines(sb.toString());
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // --- Snippets: echte Aufrufe gegen die Demo-Datenbank --------------------------------------

    private record Call(int exitCode, String out, String err) {
    }

    private static Call cli(String... args) {
        var out = new StringWriter();
        var err = new StringWriter();
        int exit = Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true)).execute(args);
        return new Call(exit, out.toString(), err.toString());
    }

    /**
     * Snippets je Sprache: Die Aufrufe laufen auf Deutsch und auf Englisch (Meldungen, Hilfe, Protokoll); die
     * deutschen im Arbeitsverzeichnis selbst (daraus entstehen auch die Folien-Screenshots).
     */
    static Map<String, Map<String, String>> snippets(Path root, Path work) throws IOException {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        I18n.Language before = I18n.current();
        try {
            for (String lang : LANGUAGES) {
                boolean english = lang.equals("en");
                I18n.force(english ? I18n.Language.ENGLISH : I18n.Language.GERMAN);
                result.put(lang, snippets(root, english ? Files.createDirectories(work.resolve("en")) : work,
                        english));
            }
        } finally {
            I18n.force(before);
        }
        return result;
    }

    static Map<String, String> snippets(Path root, Path work, boolean english) throws IOException {
        // feste Angaben zu Benutzer und Rechner im Protokoll, unabhängig vom erzeugenden Rechner
        System.setProperty(RunEnvironment.USER_PROPERTY, "MUSTER\\mmuster");
        System.setProperty(RunEnvironment.HOST_PROPERTY, "PC-4711");
        String exitCode = english ? "\nExit code: " : "\nExit-Code: ";
        // eigene In-Memory-Datenbanken je Sprache
        String db = english ? "docs_en_" : "docs_";
        Path examples = root.resolve("examples");
        Path config = Files.copy(examples.resolve("monatsreport.json"), work.resolve("monatsreport.json"));
        Files.copy(examples.resolve("Monatsreport_Template.pptx"), work.resolve("Monatsreport_Template.pptx"));
        Files.copy(examples.resolve("farben.json"), work.resolve("farben.json"));
        Files.copy(examples.resolve("beispiel-risiko.xlsx"), work.resolve("beispiel-risiko.xlsx"));
        Files.copy(examples.resolve("beispiel-jahresrenditen.csv"), work.resolve("beispiel-jahresrenditen.csv"));
        Files.copy(examples.resolve("Disclaimer.pptx"), work.resolve("Disclaimer.pptx"));
        Path excelConfig = Files.copy(examples.resolve("risikobericht.json"), work.resolve("risikobericht.json"));
        Files.copy(examples.resolve("Risikobericht_Template.xlsx"), work.resolve("Risikobericht_Template.xlsx"));
        Path wordConfig = Files.copy(examples.resolve("factsheet.json"), work.resolve("factsheet.json"));
        Files.copy(examples.resolve("Factsheet_Template.docx"), work.resolve("Factsheet_Template.docx"));
        copyTree(examples.resolve("bibliothek"), work.resolve("bibliothek"));
        Path logos = Files.createDirectories(work.resolve("logos"));
        for (String logo : List.of("F001.svg", "F002.svg")) {
            Files.copy(examples.resolve("logos").resolve(logo), logos.resolve(logo));
        }
        String script = examples.resolve("beispiel-datenbank.sql").toString().replace('\\', '/');
        Path datasources = Files.writeString(work.resolve("datasources.json"), """
                { "datasources": [
                  { "id": "fondsdaten", "jdbcUrl": "jdbc:h2:mem:%2$sfondsdaten;INIT=RUNSCRIPT FROM '%1$s'" },
                  { "id": "risiko", "type": "excel", "file": { "path": "beispiel-risiko.xlsx" } },
                  { "id": "renditen", "type": "csv",
                    "file": { "path": "beispiel-jahresrenditen.csv", "table": "jahresrenditen" } },
                  { "id": "ziele", "type": "inline", "tables": { "ziele": {
                    "columns": ["fonds", "klasse", "ziel", "sri"],
                    "rows": [["F001", "A", 0.06, 4], ["F001", "I", 0.065, 4], ["F001", "USD hedged", 0.055, 4],
                             ["F002", "A", 0.02, 2]] } } }
                ] }""".replace("%1$s", script).replace("%2$s", db));
        String c = config.toString();
        String d = datasources.toString();

        Map<String, String> s = new LinkedHashMap<>();
        s.put("help", cli("--help").out());
        s.put("help-run", cli("run", "--help").out());
        s.put("help-validate", cli("validate", "--help").out());
        s.put("help-shapes", cli("shapes", "--help").out());
        s.put("shapes", cli("shapes", "-c", c).out());
        s.put("shapes-excel", cli("shapes", "-c", excelConfig.toString()).out());
        s.put("shapes-word", cli("shapes", "-c", wordConfig.toString()).out());
        s.put("validate", cli("validate", "-c", c, "-d", d).out());
        Call dry = cli("validate", "-c", c, "-d", d, "--queries", "-p", "stichtag=" + STICHTAG, "-p", "fundId=" + FUND);
        s.put("validate-queries", dry.out() + exitCode + dry.exitCode());
        s.put("help-test-connection", cli("test-connection", "--help").out());
        s.put("test-connection", cli("test-connection", "-d", d).out());
        s.put("help-library", cli("library", "--help").out());
        s.put("library-list", cli("library", "list", "-d", d).out());
        s.put("library-show", cli("library", "show", "-d", d, "fonds/kennzahlen").out());
        s.put("library-check", cli("library", "check", "-d", d).out());

        Call run = cli("run", "-c", c, "-d", d, "-p", "stichtag=" + STICHTAG, "-p", "fundId=" + FUND);
        if (run.exitCode() > 1) {
            throw new IllegalStateException("Demo-Lauf fehlgeschlagen (" + run.exitCode() + "): " + run.out() + run.err());
        }
        s.put("run", run.out() + exitCode + run.exitCode());

        Call invalid = cli("run", "-c", c, "-d", d, "-p", "stichtag=31.13.2026");
        s.put("run-invalid", invalid.err() + exitCode + invalid.exitCode());

        Path report = work.resolve("Monatsreport_" + FUND + "_2026-10-31" + PptUpdater.REPORT_SUFFIX);
        s.put("report-json", Files.readString(report, StandardCharsets.UTF_8));

        s.replaceAll((k, v) -> normalize(v, work, root));
        return s;
    }

    /** Macht die Ausgaben unabhängig von Rechner, Verzeichnis und Laufzeit. */
    static String normalize(String text, Path work, Path root) {
        return normalize(text, List.of(work.toAbsolutePath().toString(), realPath(work).toString()),
                root.resolve("examples").toString(), java.io.File.separator);
    }

    /**
     * Wie oben, mit Pfaden als Text (testbar auch für Windows-Pfade auf anderen Systemen).
     *
     * @param workPaths Schreibweisen des Arbeitsverzeichnisses (absolut und aufgelöst)
     * @param separator Pfadtrenner des Systems
     */
    static String normalize(String text, List<String> workPaths, String examples, String separator) {
        String t = normalizeNewlines(text);
        for (String path : workPaths) {
            // im JSON-Protokoll stehen Windows-Pfade mit verdoppelten Backslashes
            String jsonPath = path.replace("\\", "\\\\");
            t = t.replace(jsonPath + "\\\\", "").replace(path + separator, "")
                    .replace(path.replace('\\', '/') + "/", "").replace(jsonPath, ".").replace(path, ".");
        }
        t = t.replace(examples.replace("\\", "\\\\") + "\\\\", "examples/").replace(examples + separator, "examples/");
        t = t.replaceAll("\\((\\d+) ms\\)", "(850 ms)");
        // Gesamtdauer steht im JSON auf oberster Ebene (2 Leerzeichen), Binding-Dauern tiefer
        t = t.replaceAll("(?m)^  \"durationMs\" : \\d+", "  \"durationMs\" : 850");
        t = t.replaceAll("(?m)^( {4,})\"durationMs\" : \\d+", "$1\"durationMs\" : 15");
        t = t.replaceAll("\"startedAt\" : \"[^\"]+\"", "\"startedAt\" : \"2026-11-18T07:30:00Z\"");
        return t.stripTrailing();
    }

    private static Path realPath(Path p) {
        try {
            return p.toRealPath();
        } catch (IOException e) {
            return p.toAbsolutePath();
        }
    }

    private static String normalizeNewlines(String s) {
        return s.replace("\r\n", "\n");
    }

    // --- Screenshots ---------------------------------------------------------------------------

    /** Rendert Vorlage und Ergebnis des Demo-Laufs als PNG je Folie (LibreOffice Impress nötig). */
    private static void screenshots(Path root, Path work) throws Exception {
        String soffice = System.getenv().getOrDefault("SOFFICE", "soffice");
        Path images = Files.createDirectories(root.resolve("docs/images"));
        Path pdfDir = Files.createDirectories(work.resolve("pdf"));
        Path profile = work.resolve("lo-profile");

        Map<String, Path> decks = Map.of(
                "template", work.resolve("Monatsreport_Template.pptx"),
                "result", work.resolve("Monatsreport_" + FUND + "_2026-10-31.pptx"));
        for (var deck : decks.entrySet()) {
            List<String> command = new ArrayList<>(List.of(soffice, "-env:UserInstallation=" + profile.toUri(),
                    "--headless", "--convert-to", "pdf", "--outdir", pdfDir.toString(), deck.getValue().toString()));
            Process process;
            try {
                process = new ProcessBuilder(command).redirectErrorStream(true).start();
            } catch (IOException e) {
                System.err.println("WARNUNG: LibreOffice (soffice) nicht gefunden – Screenshots bleiben unverändert."
                        + " Pfad über Umgebungsvariable SOFFICE angeben.");
                return;
            }
            String log = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(3, TimeUnit.MINUTES) || process.exitValue() != 0) {
                throw new IllegalStateException("LibreOffice-Konvertierung fehlgeschlagen: " + log);
            }
            String pdfName = deck.getValue().getFileName().toString().replaceFirst("\\.pptx$", ".pdf");
            Path pdf = pdfDir.resolve(pdfName);
            if (!Files.exists(pdf)) {
                throw new IllegalStateException("Keine PDF erzeugt (LibreOffice Impress installiert?): " + log);
            }
            try (var doc = Loader.loadPDF(pdf.toFile())) {
                PDFRenderer renderer = new PDFRenderer(doc);
                for (int i = 0; i < doc.getNumberOfPages(); i++) {
                    float widthPt = doc.getPage(i).getMediaBox().getWidth();
                    BufferedImage image = renderer.renderImage(i, 1280f / widthPt, ImageType.RGB);
                    Path png = images.resolve(deck.getKey() + "-" + (i + 1) + ".png");
                    ImageIO.write(image, "png", png.toFile());
                    System.out.println("Screenshot: docs/images/" + png.getFileName());
                }
            }
        }
    }

    /** Übernimmt die Screenshots der UI-Tests als {@code docs/images/ui-<name>.png}. */
    private static void copyUiScreenshots(Path source, Path images) throws IOException {
        if (!Files.isDirectory(source)) {
            System.err.println("WARNUNG: keine Screenshots der Oberfläche in " + source);
            return;
        }
        try (Stream<Path> files = Files.list(source)) {
            for (Path png : files.filter(f -> f.toString().endsWith(".png")).sorted().toList()) {
                Path target = images.resolve("ui-" + png.getFileName());
                Files.copy(png, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Screenshot: docs/images/" + target.getFileName());
            }
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    /** Kopiert einen Ordner samt Unterordnern (z. B. die Abfrage-Bibliothek). */
    static void copyTree(Path from, Path to) throws IOException {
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
