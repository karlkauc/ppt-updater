package com.pptupdater.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pptupdater.core.PptUpdater;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Erzeugt den Testnachweis einer Version ({@code build/testnachweis/testnachweis-de.html} und {@code -en.html}).
 *
 * <p>Er liest, was der Build hinterlassen hat: JUnit-Ergebnisse ({@code build/test-results/test}), Abdeckung
 * ({@code jacocoTestReport.xml}), SpotBugs ({@code build/reports/spotbugs/main.xml}), die geprüfte Lizenzliste und,
 * falls gelaufen, den Bericht von OWASP Dependency-Check. Der Nachweis wird nicht eingecheckt, weil sich Zahlen und
 * Dauer mit jedem Lauf ändern. Aufruf: {@code ./gradlew testNachweis}.
 */
public final class TestEvidenceGenerator {

    /** Module, deren Ergebnisse in den Nachweis eingehen (in dieser Reihenfolge). */
    static final List<String> MODULES = List.of("ppt-updater-core", "ppt-updater-cli", "ppt-updater-ui",
            "ppt-updater-docs");

    private TestEvidenceGenerator() {
    }

    // --- Daten ---------------------------------------------------------------------------------

    /** Ein Testfall, der fehlgeschlagen ist oder übersprungen wurde. */
    record Case(String className, String name, String message) {
    }

    /** Ergebnis einer Testklasse (eine JUnit-XML-Datei). */
    record Suite(String name, int tests, int failed, int skipped, double seconds, List<Case> failures,
                 List<Case> skips) {
    }

    /** Abdeckung aus JaCoCo: abgedeckt und gesamt je Zähler. */
    record Coverage(long linesCovered, long lines, long branchesCovered, long branches) {

        static String percent(long covered, long total, Locale locale) {
            return total == 0 ? "–" : String.format(locale, "%.1f %%", 100.0 * covered / total);
        }
    }

    /** Ergebnisse eines Moduls. */
    record Module(String name, List<Suite> suites, Optional<Coverage> coverage, Optional<Integer> spotbugs) {

        int tests() {
            return suites.stream().mapToInt(Suite::tests).sum();
        }

        int failed() {
            return suites.stream().mapToInt(Suite::failed).sum();
        }

        int skipped() {
            return suites.stream().mapToInt(Suite::skipped).sum();
        }

        double seconds() {
            return suites.stream().mapToDouble(Suite::seconds).sum();
        }
    }

    /** Ergebnis des Schwachstellen-Scans. */
    record Scan(String date, int dependencies, int vulnerable, int vulnerabilities) {
    }

    /** Alles, was im Nachweis steht. */
    record Evidence(String version, ZonedDateTime created, String commit, boolean localChanges, String java,
                    String os, List<Module> modules, Optional<Integer> licenses, Optional<Scan> scan) {

        int tests() {
            return modules.stream().mapToInt(Module::tests).sum();
        }

        int failed() {
            return modules.stream().mapToInt(Module::failed).sum();
        }

        int skipped() {
            return modules.stream().mapToInt(Module::skipped).sum();
        }
    }

    // --- Aufruf --------------------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        Path root = Path.of(".");
        Path out = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--root" -> root = Path.of(args[++i]);
                case "--out" -> out = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("Unbekanntes Argument: " + args[i]);
            }
        }
        root = root.toAbsolutePath().normalize();
        Path target = out != null ? out : root.resolve("build/testnachweis");
        Evidence evidence = collect(root, ZonedDateTime.now());
        if (evidence.tests() == 0) {
            throw new IllegalStateException("Keine Testergebnisse gefunden – vorher ./gradlew test ausführen");
        }
        Files.createDirectories(target);
        for (String lang : DocsGenerator.LANGUAGES) {
            Path file = target.resolve("testnachweis-" + lang + ".html");
            Files.writeString(file, html(evidence, lang.equals("en")), StandardCharsets.UTF_8);
            System.out.println("Geschrieben: " + root.relativize(file));
        }
    }

    // --- Einlesen ------------------------------------------------------------------------------

    static Evidence collect(Path root, ZonedDateTime created) throws IOException {
        List<Module> modules = new ArrayList<>();
        for (String name : MODULES) {
            Path build = root.resolve(name).resolve("build");
            modules.add(new Module(name, suites(build.resolve("test-results/test")),
                    coverage(build.resolve("reports/jacoco/test/jacocoTestReport.xml")),
                    spotbugs(build.resolve("reports/spotbugs/main.xml"))));
        }
        Path ui = root.resolve("ppt-updater-ui/build/reports");
        Optional<Scan> scan = scan(ui.resolve("dependency-check-report.json"))
                .or(() -> scan(ui.resolve("dependency-check/dependency-check-report.json")));
        String commit = git(root, "rev-parse", "--short=12", "HEAD").orElse("?");
        boolean localChanges = git(root, "status", "--porcelain").map(s -> !s.isBlank()).orElse(false);
        return new Evidence(PptUpdater.VERSION, created, commit, localChanges,
                System.getProperty("java.vendor", "") + " " + System.getProperty("java.version", ""),
                System.getProperty("os.name", "") + " " + System.getProperty("os.version", ""),
                modules, licenses(ui.resolve("licenses/licenses.json")), scan);
    }

    static List<Suite> suites(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Suite> suites = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.getFileName().toString().matches("TEST-.*\\.xml")).sorted().toList()) {
                suites.add(suite(parse(file)));
            }
        }
        suites.sort(Comparator.comparing(Suite::name));
        return suites;
    }

    static Suite suite(Document doc) {
        Element s = doc.getDocumentElement();
        List<Case> failures = new ArrayList<>();
        List<Case> skips = new ArrayList<>();
        NodeList cases = s.getElementsByTagName("testcase");
        for (int i = 0; i < cases.getLength(); i++) {
            Element c = (Element) cases.item(i);
            for (Node n = c.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element e) {
                    Case found = new Case(c.getAttribute("classname"), c.getAttribute("name"),
                            firstLine(e.getAttribute("message")));
                    switch (e.getTagName()) {
                        case "failure", "error" -> failures.add(found);
                        case "skipped" -> skips.add(found);
                        default -> {
                            // system-out, system-err
                        }
                    }
                }
            }
        }
        return new Suite(s.getAttribute("name"), integer(s, "tests"),
                integer(s, "failures") + integer(s, "errors"), integer(s, "skipped"),
                decimal(s.getAttribute("time")), failures, skips);
    }

    static Optional<Coverage> coverage(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        Element report = parse(file).getDocumentElement();
        long[] lines = {0, 0};
        long[] branches = {0, 0};
        // nur die Zähler direkt unter <report> (Summe des Moduls), nicht die je Paket oder Klasse
        for (Node n = report.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals("counter")) {
                long missed = Long.parseLong(e.getAttribute("missed"));
                long covered = Long.parseLong(e.getAttribute("covered"));
                long[] target = switch (e.getAttribute("type")) {
                    case "LINE" -> lines;
                    case "BRANCH" -> branches;
                    default -> null;
                };
                if (target != null) {
                    target[0] = covered;
                    target[1] = covered + missed;
                }
            }
        }
        return Optional.of(new Coverage(lines[0], lines[1], branches[0], branches[1]));
    }

    static Optional<Integer> spotbugs(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(parse(file).getElementsByTagName("BugInstance").getLength());
    }

    static Optional<Integer> licenses(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(new ObjectMapper().readTree(file.toFile()).size());
    }

    static Optional<Scan> scan(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            JsonNode report = new ObjectMapper().readTree(file.toFile());
            int dependencies = 0;
            int vulnerable = 0;
            int vulnerabilities = 0;
            for (JsonNode d : report.path("dependencies")) {
                dependencies++;
                int count = d.path("vulnerabilities").size();
                if (count > 0) {
                    vulnerable++;
                    vulnerabilities += count;
                }
            }
            return Optional.of(new Scan(report.path("projectInfo").path("reportDate").asText("?"), dependencies,
                    vulnerable, vulnerabilities));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Liest XML ohne externe Entitäten und ohne DTD (JaCoCo verweist auf {@code report.dtd}). */
    static Document parse(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(in);
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException(file + ": " + e.getMessage(), e);
        }
    }

    private static Optional<String> git(Path root, String... args) {
        List<String> command = new ArrayList<>(List.of("git", "-C", root.toString()));
        command.addAll(List.of(args));
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (!p.waitFor(30, TimeUnit.SECONDS) || p.exitValue() != 0) {
                return Optional.empty();
            }
            return Optional.of(out);
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static int integer(Element e, String attribute) {
        String v = e.getAttribute(attribute);
        return v.isEmpty() ? 0 : Integer.parseInt(v);
    }

    private static double decimal(String v) {
        return v.isEmpty() ? 0 : Double.parseDouble(v.replace(",", ""));
    }

    private static String firstLine(String text) {
        String t = text.strip();
        int nl = t.indexOf('\n');
        String line = nl < 0 ? t : t.substring(0, nl);
        return line.length() > 300 ? line.substring(0, 300) + " …" : line;
    }

    // --- HTML ----------------------------------------------------------------------------------

    /** Texte des Nachweises in einer Sprache. */
    private record Texts(String lang, String title, String intro, String head, String version, String created,
                         String commit, String localChanges, String java, String os, String result, String passed,
                         String failedResult, String totals, String module, String tests, String failed,
                         String skipped, String duration, String lines, String branches, String spotbugs,
                         String perClass, String testClass, String failures, String skips, String reason,
                         String checks, String licenseCheck, String licenseResult, String scanCheck,
                         String scanResult, String notRun, String spotbugsCheck, String spotbugsResult,
                         String docsCheck, String docsResult, String postgres) {
    }

    private static final Texts DE = new Texts("de", "Testnachweis",
            "Automatisch erzeugt aus den Ergebnissen des Builds. Jede Zahl stammt aus den Berichten der Werkzeuge"
                    + " (JUnit, JaCoCo, SpotBugs, CycloneDX, OWASP Dependency-Check).",
            "Angaben zum Build", "Version", "Erstellt", "Git-Commit", "mit nicht eingecheckten Änderungen",
            "Java", "Betriebssystem", "Ergebnis", "Alle Tests bestanden", "Tests fehlgeschlagen",
            "Übersicht je Modul", "Modul", "Tests", "Fehlgeschlagen", "Übersprungen", "Dauer",
            "Zeilenabdeckung", "Zweigabdeckung", "SpotBugs-Funde", "Testklassen", "Testklasse",
            "Fehlgeschlagene Tests", "Übersprungene Tests", "Grund", "Weitere Prüfungen", "Lizenzprüfung",
            "%d Bibliotheken mit freigegebener Lizenz (config/licenses/allowed-licenses.txt)",
            "Schwachstellen-Scan (OWASP Dependency-Check)",
            "Bericht vom %s: %d Bibliotheken geprüft, %d mit bekannten Schwachstellen (%d Einträge)",
            "nicht ausgeführt", "Statische Analyse (SpotBugs)", "%d Funde in %d Modulen",
            "Dokumentation (DocsTest)",
            "Teil der Tests von ppt-updater-docs: Seiten aktuell, jeder Befehl, jede Option und jedes Feld beschrieben",
            "PostgresIT läuft nur mit scripts/postgres-test.sh (PostgreSQL in Docker) und ist sonst übersprungen.");

    private static final Texts EN = new Texts("en", "Test evidence",
            "Generated automatically from the build results. Every number comes from the tools' reports"
                    + " (JUnit, JaCoCo, SpotBugs, CycloneDX, OWASP Dependency-Check).",
            "Build details", "Version", "Created", "Git commit", "with uncommitted changes",
            "Java", "Operating system", "Result", "All tests passed", "Tests failed",
            "Summary per module", "Module", "Tests", "Failed", "Skipped", "Duration",
            "Line coverage", "Branch coverage", "SpotBugs findings", "Test classes", "Test class",
            "Failed tests", "Skipped tests", "Reason", "Further checks", "License check",
            "%d libraries with an approved license (config/licenses/allowed-licenses.txt)",
            "Vulnerability scan (OWASP Dependency-Check)",
            "Report of %s: %d libraries checked, %d with known vulnerabilities (%d entries)",
            "not run", "Static analysis (SpotBugs)", "%d findings in %d modules",
            "Documentation (DocsTest)",
            "Part of the ppt-updater-docs tests: pages up to date, every command, option and field described",
            "PostgresIT only runs with scripts/postgres-test.sh (PostgreSQL in Docker) and is skipped otherwise.");

    static String html(Evidence e, boolean english) {
        Texts t = english ? EN : DE;
        Locale locale = english ? Locale.ENGLISH : Locale.GERMAN;
        StringBuilder h = new StringBuilder();
        h.append("<!doctype html>\n<html lang=\"").append(t.lang()).append("\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                .append("<title>PPT Updater – ").append(t.title()).append(' ').append(esc(e.version()))
                .append("</title>\n<style>\n").append(STYLE).append("</style>\n</head>\n<body>\n");
        h.append("<h1>PPT Updater – ").append(t.title()).append("</h1>\n<p class=\"lead\">").append(t.intro())
                .append("</p>\n");

        boolean ok = e.failed() == 0;
        h.append("<p class=\"result ").append(ok ? "ok" : "err").append("\">").append(t.result()).append(": ")
                .append(ok ? t.passed() : t.failedResult()).append(" – ")
                .append(e.tests()).append(' ').append(t.tests()).append(", ")
                .append(e.failed()).append(' ').append(t.failed().toLowerCase(locale)).append(", ")
                .append(e.skipped()).append(' ').append(t.skipped().toLowerCase(locale)).append("</p>\n");

        h.append("<h2>").append(t.head()).append("</h2>\n<table>\n");
        row(h, t.version(), esc(e.version()));
        row(h, t.created(), esc(e.created().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX"))));
        row(h, t.commit(), "<code>" + esc(e.commit()) + "</code>"
                + (e.localChanges() ? " <span class=\"warn\">(" + t.localChanges() + ")</span>" : ""));
        row(h, t.java(), esc(e.java().strip()));
        row(h, t.os(), esc(e.os().strip()));
        h.append("</table>\n");

        h.append("<h2>").append(t.totals()).append("</h2>\n<table>\n<tr><th>").append(t.module())
                .append("</th><th>").append(t.tests()).append("</th><th>").append(t.failed()).append("</th><th>")
                .append(t.skipped()).append("</th><th>").append(t.duration()).append("</th><th>").append(t.lines())
                .append("</th><th>").append(t.branches()).append("</th></tr>\n");
        for (Module m : e.modules()) {
            String lines = m.coverage().map(c -> Coverage.percent(c.linesCovered(), c.lines(), locale)).orElse("–");
            String branches = m.coverage().map(c -> Coverage.percent(c.branchesCovered(), c.branches(), locale)).orElse("–");
            h.append("<tr><td><code>").append(m.name()).append("</code></td><td class=\"num\">").append(m.tests())
                    .append("</td><td class=\"num").append(m.failed() > 0 ? " err" : "").append("\">")
                    .append(m.failed()).append("</td><td class=\"num\">").append(m.skipped())
                    .append("</td><td class=\"num\">").append(seconds(m.seconds(), locale))
                    .append("</td><td class=\"num\">").append(lines).append("</td><td class=\"num\">").append(branches)
                    .append("</td></tr>\n");
        }
        h.append("</table>\n");

        h.append("<h2>").append(t.checks()).append("</h2>\n<table>\n");
        int bugs = e.modules().stream().mapToInt(m -> m.spotbugs().orElse(0)).sum();
        long analysed = e.modules().stream().filter(m -> m.spotbugs().isPresent()).count();
        row(h, t.spotbugsCheck(), analysed == 0 ? t.notRun()
                : String.format(locale, t.spotbugsResult(), bugs, analysed));
        row(h, t.licenseCheck(), e.licenses().map(n -> String.format(locale, t.licenseResult(), n))
                .orElse(t.notRun()));
        row(h, t.scanCheck(), e.scan().map(s -> esc(String.format(locale, t.scanResult(), s.date(),
                s.dependencies(), s.vulnerable(), s.vulnerabilities()))).orElse(t.notRun()));
        row(h, t.docsCheck(), t.docsResult());
        h.append("</table>\n");

        List<Case> failures = e.modules().stream().flatMap(m -> m.suites().stream())
                .flatMap(s -> s.failures().stream()).toList();
        if (!failures.isEmpty()) {
            h.append("<h2>").append(t.failures()).append("</h2>\n");
            cases(h, failures, t);
        }
        List<Case> skips = e.modules().stream().flatMap(m -> m.suites().stream())
                .flatMap(s -> s.skips().stream()).toList();
        if (!skips.isEmpty()) {
            h.append("<h2>").append(t.skips()).append("</h2>\n");
            if (skips.stream().anyMatch(c -> c.className().endsWith("PostgresIT"))) {
                h.append("<p>").append(t.postgres()).append("</p>\n");
            }
            cases(h, skips, t);
        }

        h.append("<h2>").append(t.perClass()).append("</h2>\n");
        for (Module m : e.modules()) {
            if (m.suites().isEmpty()) {
                continue;
            }
            h.append("<h3><code>").append(m.name()).append("</code></h3>\n<table>\n<tr><th>").append(t.testClass())
                    .append("</th><th>").append(t.tests()).append("</th><th>").append(t.failed()).append("</th><th>")
                    .append(t.skipped()).append("</th><th>").append(t.duration()).append("</th></tr>\n");
            for (Suite s : m.suites()) {
                h.append("<tr><td><code>").append(esc(s.name())).append("</code></td><td class=\"num\">")
                        .append(s.tests()).append("</td><td class=\"num").append(s.failed() > 0 ? " err" : "")
                        .append("\">").append(s.failed()).append("</td><td class=\"num\">").append(s.skipped())
                        .append("</td><td class=\"num\">").append(seconds(s.seconds(), locale)).append("</td></tr>\n");
            }
            h.append("</table>\n");
        }
        h.append("<p class=\"meta\">PPT Updater ").append(esc(e.version())).append("</p>\n</body>\n</html>\n");
        return h.toString();
    }

    private static void cases(StringBuilder h, List<Case> cases, Texts t) {
        h.append("<table>\n<tr><th>").append(t.testClass()).append("</th><th>").append(t.tests())
                .append("</th><th>").append(t.reason()).append("</th></tr>\n");
        for (Case c : cases) {
            h.append("<tr><td><code>").append(esc(c.className())).append("</code></td><td>").append(esc(c.name()))
                    .append("</td><td>").append(c.message().isEmpty() ? "–" : esc(c.message())).append("</td></tr>\n");
        }
        h.append("</table>\n");
    }

    private static void row(StringBuilder h, String label, String value) {
        h.append("<tr><th>").append(label).append("</th><td>").append(value).append("</td></tr>\n");
    }

    private static String seconds(double s, Locale locale) {
        return String.format(locale, "%.1f s", s);
    }

    private static String esc(String text) {
        return DocsGenerator.escape(text).replace("\"", "&quot;");
    }

    private static final String STYLE = """
            body { font: 15px/1.5 "Segoe UI", system-ui, sans-serif; color: #242424; max-width: 1000px;
                   margin: 32px auto; padding: 0 16px; }
            h1 { font-size: 1.6rem; margin-bottom: 4px; }
            h2 { font-size: 1.2rem; margin-top: 28px; border-bottom: 2px solid #c43e1c; padding-bottom: 2px; }
            h3 { font-size: 1rem; margin-top: 18px; }
            table { border-collapse: collapse; margin: 10px 0 18px; width: 100%; }
            th, td { border: 1px solid #d1d1d1; padding: 4px 8px; text-align: left; vertical-align: top; }
            th { background: #f5f5f5; font-weight: 600; }
            td.num { text-align: right; white-space: nowrap; }
            td code { overflow-wrap: anywhere; }
            code { font-family: Consolas, "Cascadia Mono", monospace; font-size: .9em; }
            .lead, .meta { color: #5c5c5c; }
            .result { font-weight: 600; padding: 8px 12px; border-radius: 4px; }
            .result.ok { background: #dff6dd; color: #107c10; }
            .result.err { background: #fde7e9; color: #c42b1c; }
            .err { color: #c42b1c; font-weight: 600; }
            .warn { color: #9d5d00; }
            @media print { body { margin: 0; max-width: none; } }
            """;
}
