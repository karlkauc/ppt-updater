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
import picocli.CommandLine;

/**
 * Generates the documentation site in {@code docs/} (GitHub Pages) from the sources in
 * {@code ppt-updater-docs/src/site/}: the user manual ({@code en.html}, {@code de.html}), the IT handbook
 * ({@code it-en.html}, {@code it-de.html}), the start page ({@code landing.html}) and the shared
 * {@code layout.html}.
 *
 * <p>A source holds only content. {@code <!--@page name | Title-->} starts a page; the generator writes it as
 * {@code docs/<lang>/<name>.html} with title bar, search, language switch to the same page, sidebar (all pages,
 * sections of the current page) and previous/next links. Links in the sources stay simple ({@code #id},
 * {@code it-en.html#id}, {@code de.html#id}); the generator points them to the page that holds the id.
 *
 * <p>Everything that can be derived from the program is inserted by actually running the demo:
 * <ul>
 *   <li>{@code <!--@snippet name-->}: output of a command line call (help, run, report …)</li>
 *   <li>{@code <!--@file name-->}: content of an example file from {@code examples/}</li>
 *   <li>{@code <!--@version-->}: version of the app</li>
 * </ul>
 * Screenshots of the slides before and after the run are rendered by LibreOffice Impress ({@code soffice}).
 * Per language, {@code search-index.js} holds the text of every section for the search in the pages.
 *
 * <p>Run: {@code ./gradlew docs}. A test checks that the committed site is up to date.
 */
public final class DocsGenerator {

    /** Languages of the site; the first one is the primary language. */
    public static final List<String> LANGUAGES = List.of("en", "de");
    /** Source prefixes per language: user manual ({@code en.html}) and IT handbook ({@code it-en.html}). */
    public static final List<String> SOURCES = List.of("", "it-");
    /** Folder of the sources, relative to the project root. */
    public static final String SITE = "ppt-updater-docs/src/site/";

    private static final Pattern MARKER = Pattern.compile("<!--@(snippet|file|version)(?:\\s+([\\w.-]+))?\\s*-->");
    private static final Pattern PAGE = Pattern.compile("<!--@page\\s+([\\w-]+)\\s*\\|\\s*(.*?)\\s*-->\\n?");
    private static final Pattern HEADING = Pattern.compile("<h([1-3]) id=\"([^\"]+)\"[^>]*>(.*?)</h\\1>", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("(href|src)=\"([^\"]*)\"");
    private static final Pattern SIBLING = Pattern.compile("(it-)?(de|en)\\.html(?:#([\\w-]+))?");
    private static final String AS_OF_DATE = "31.10.2026";
    private static final String FUND = "F001";

    /** Texts of the layout per language. */
    private static final Map<String, Map<String, String>> LABELS = Map.of(
            "en", Map.ofEntries(Map.entry("manual", "Manual"), Map.entry("menu", "Menu"),
                    Map.entry("search", "Search"), Map.entry("no-results", "No results"),
                    Map.entry("language", "Language"), Map.entry("theme", "Light/Dark"),
                    Map.entry("contents", "Contents"), Map.entry("download", "Download"),
                    Map.entry("version-label", "Version"), Map.entry("previous", "Previous"),
                    Map.entry("next", "Next"), Map.entry("it-group", "For IT departments"),
                    Map.entry("name", "English")),
            "de", Map.ofEntries(Map.entry("manual", "Handbuch"), Map.entry("menu", "Menü"),
                    Map.entry("search", "Suchen"), Map.entry("no-results", "Keine Treffer"),
                    Map.entry("language", "Sprache"), Map.entry("theme", "Hell/Dunkel"),
                    Map.entry("contents", "Inhalt"), Map.entry("download", "Download"),
                    Map.entry("version-label", "Version"), Map.entry("previous", "Zurück"),
                    Map.entry("next", "Weiter"), Map.entry("it-group", "Für die IT"),
                    Map.entry("name", "Deutsch")));

    /** A page of the site: name (file name without {@code .html}), title, content and source. */
    record Page(String name, String title, String content, String source, boolean itHandbook) {
    }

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
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        root = root.toAbsolutePath().normalize();
        Path work = Files.createTempDirectory("ppt-updater-docs");
        try {
            Map<String, Map<String, String>> snippets = snippets(root, work);
            Path docs = root.resolve("docs");
            Map<String, String> site = html(root, snippets);
            removeStaleFiles(docs, site.keySet());
            for (var file : site.entrySet()) {
                Path target = docs.resolve(file.getKey());
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.getValue(), StandardCharsets.UTF_8);
                System.out.println("Written: docs/" + file.getKey());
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

    /** Generates the files of the site (without screenshots), e.g. for the freshness check. */
    public static Map<String, String> generateHtml(Path root) throws Exception {
        Path work = Files.createTempDirectory("ppt-updater-docs");
        try {
            return html(root, snippets(root, work));
        } finally {
            deleteRecursively(work);
        }
    }

    /** Pages of the language folders that the generator no longer writes (renamed or removed pages). */
    private static void removeStaleFiles(Path docs, java.util.Set<String> generated) throws IOException {
        for (String lang : LANGUAGES) {
            Path dir = docs.resolve(lang);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                for (Path f : files.toList()) {
                    if (!generated.contains(lang + "/" + f.getFileName())) {
                        Files.delete(f);
                        System.out.println("Removed: docs/" + lang + "/" + f.getFileName());
                    }
                }
            }
        }
    }

    // --- HTML ---------------------------------------------------------------------------------

    /** All files of the site, keyed by their path below {@code docs/}. */
    private static Map<String, String> html(Path root, Map<String, Map<String, String>> snippets)
            throws IOException {
        String layout = read(root, SITE + "layout.html");
        Map<String, List<Page>> pages = new LinkedHashMap<>();
        Map<String, Map<String, String>> ids = new LinkedHashMap<>();
        for (String lang : LANGUAGES) {
            List<Page> list = new ArrayList<>();
            for (String prefix : SOURCES) {
                String source = SITE + prefix + lang + ".html";
                list.addAll(pages(fill(read(root, source), root, snippets.get(lang), source), source,
                        !prefix.isEmpty()));
            }
            pages.put(lang, list);
            Map<String, String> idToPage = new LinkedHashMap<>();
            for (Page page : list) {
                Matcher m = Pattern.compile(" id=\"([^\"]+)\"").matcher(page.content());
                while (m.find()) {
                    idToPage.putIfAbsent(m.group(1), page.name());
                }
            }
            ids.put(lang, idToPage);
        }
        Map<String, String> site = new LinkedHashMap<>();
        site.put("index.html", generatedFrom(SITE + "landing.html")
                + fill(read(root, SITE + "landing.html"), root, snippets.get(LANGUAGES.getFirst()),
                SITE + "landing.html"));
        site.put(".nojekyll", "");
        for (String lang : LANGUAGES) {
            List<Page> list = pages.get(lang);
            StringBuilder index = new StringBuilder("window.PPT_SEARCH = [");
            for (int i = 0; i < list.size(); i++) {
                Page page = list.get(i);
                String content = links(page.content(), lang, page.name(), ids);
                site.put(lang + "/" + page.name() + ".html",
                        render(layout, lang, page, content, list, i == 0 ? null : list.get(i - 1),
                                i == list.size() - 1 ? null : list.get(i + 1)));
                searchEntries(page, content, index);
            }
            if (index.charAt(index.length() - 1) == ',') {
                index.setLength(index.length() - 1);
            }
            site.put(lang + "/search-index.js", index.append("\n];\n").toString());
        }
        return site;
    }

    private static String read(Path root, String source) throws IOException {
        return normalizeNewlines(Files.readString(root.resolve(source), StandardCharsets.UTF_8));
    }

    private static String generatedFrom(String source) {
        return "<!-- Generated from " + source + " by ./gradlew docs – do not edit -->\n";
    }

    /** Splits a filled source into its pages at the {@code <!--@page-->} markers. */
    static List<Page> pages(String text, String source, boolean itHandbook) {
        List<Page> result = new ArrayList<>();
        Matcher m = PAGE.matcher(text);
        int start = -1;
        String name = null;
        String title = null;
        while (m.find()) {
            if (name != null) {
                result.add(new Page(name, title, text.substring(start, m.start()).strip(), source, itHandbook));
            } else if (!text.substring(0, m.start()).isBlank()) {
                throw new IllegalArgumentException(source + ": text before the first <!--@page--> marker");
            }
            name = m.group(1);
            title = m.group(2);
            start = m.end();
        }
        if (name == null) {
            throw new IllegalArgumentException(source + ": no <!--@page name | Title--> marker");
        }
        result.add(new Page(name, title, text.substring(start).strip(), source, itHandbook));
        return result;
    }

    /** Points links of the sources to the generated pages ({@code #id} → {@code page.html#id}). */
    static String links(String content, String lang, String page, Map<String, Map<String, String>> ids) {
        Matcher m = LINK.matcher(content);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String target = m.group(2);
            String rewritten = target;
            if (target.startsWith("images/") || target.startsWith("assets/")) {
                rewritten = "../" + target;
            } else if (target.startsWith("#")) {
                String id = target.substring(1);
                String owner = ids.get(lang).get(id);
                rewritten = owner == null || owner.equals(page) ? target : owner + ".html" + target;
            } else {
                Matcher sibling = SIBLING.matcher(target);
                if (sibling.matches()) {
                    String targetLang = sibling.group(2);
                    String id = sibling.group(3);
                    String owner = id != null ? ids.get(targetLang).getOrDefault(id, "index")
                            : sibling.group(1) != null ? "it-handbook" : "index";
                    rewritten = (targetLang.equals(lang) ? "" : "../" + targetLang + "/") + owner + ".html"
                            + (id != null ? "#" + id : "");
                }
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + "=\"" + rewritten + "\""));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String render(String layout, String lang, Page page, String content, List<Page> all,
                                 Page previous, Page next) {
        Map<String, String> labels = LABELS.get(lang);
        String other = LANGUAGES.stream().filter(l -> !l.equals(lang)).findFirst().orElseThrow();
        StringBuilder tabs = new StringBuilder();
        for (String l : LANGUAGES) {
            tabs.append("<a href=\"").append(l.equals(lang) ? "" : "../" + l + "/").append(page.name())
                    .append(".html\" hreflang=\"").append(l).append('"')
                    .append(l.equals(lang) ? " aria-current=\"page\"" : "").append('>')
                    .append(LABELS.get(l).get("name")).append("</a>");
        }
        StringBuilder pager = new StringBuilder("<nav class=\"pager\">");
        if (previous != null) {
            pager.append("<a class=\"previous\" href=\"").append(previous.name()).append(".html\"><small>")
                    .append(labels.get("previous")).append("</small>").append(previous.title()).append("</a>");
        }
        if (next != null) {
            pager.append("<a class=\"next\" href=\"").append(next.name()).append(".html\"><small>")
                    .append(labels.get("next")).append("</small>").append(next.title()).append("</a>");
        }
        pager.append("</nav>");
        Map<String, String> values = new LinkedHashMap<>(labels);
        values.put("lang", lang);
        values.put("other-lang", other);
        values.put("page", page.name());
        values.put("title", page.title());
        values.put("version", PptUpdater.VERSION);
        values.put("language-tabs", tabs.toString());
        values.put("nav", nav(lang, page, all));
        values.put("content", withTitle(page, content));
        values.put("pager", pager.toString());
        Matcher m = Pattern.compile("\\{\\{([\\w-]+)}}").matcher(layout);
        StringBuilder sb = new StringBuilder(generatedFrom(page.source()));
        while (m.find()) {
            String value = values.get(m.group(1));
            if (value == null) {
                throw new IllegalArgumentException("layout.html: unknown placeholder {{" + m.group(1) + "}}");
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(value));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Every page gets one {@code <h1>}: its single {@code <h2>} becomes it, otherwise the title of the page. */
    private static String withTitle(Page page, String content) {
        if (content.contains("<h1")) {
            return content;
        }
        long h2 = Pattern.compile("<h2[ >]").matcher(content).results().count();
        if (h2 == 1) {
            return content.replaceFirst("<h2( [^>]*)?>(.*?)</h2>", "<h1$1>$2</h1>");
        }
        return "<h1>" + page.title() + "</h1>\n\n" + content;
    }

    /** Sidebar: all pages, the current one with its sections ({@code <h2>}, {@code <h3>} with id). */
    private static String nav(String lang, Page current, List<Page> all) {
        StringBuilder sb = new StringBuilder("    <ol>\n");
        boolean itGroup = false;
        for (Page page : all) {
            if (page.itHandbook() && !itGroup) {
                sb.append("    </ol>\n    <p class=\"group\">").append(LABELS.get(lang).get("it-group"))
                        .append("</p>\n    <ol>\n");
                itGroup = true;
            }
            boolean isCurrent = page.name().equals(current.name());
            sb.append("      <li").append(isCurrent ? " class=\"current\"" : "").append("><a href=\"")
                    .append(page.name()).append(".html\"").append(isCurrent ? " aria-current=\"page\"" : "")
                    .append('>').append(page.title()).append("</a>");
            if (isCurrent) {
                sb.append(sections(page));
            }
            sb.append("</li>\n");
        }
        return sb.append("    </ol>").toString();
    }

    private static String sections(Page page) {
        StringBuilder sb = new StringBuilder("\n        <ol>");
        boolean openH3 = false;
        boolean any = false;
        // a page with a single <h2> shows it as its title: list its <h3> directly
        boolean flat = Pattern.compile("<h2[ >]").matcher(page.content()).results().count() == 1;
        Matcher m = HEADING.matcher(page.content());
        while (m.find()) {
            String level = flat ? (m.group(1).equals("3") ? "2" : "skip") : m.group(1);
            String link = "<a href=\"#" + m.group(2) + "\">" + m.group(3).replaceAll("<[^>]+>", "").strip() + "</a>";
            if (level.equals("2")) {
                if (openH3) {
                    sb.append("</ol>");
                    openH3 = false;
                }
                if (any) {
                    sb.append("</li>");
                }
                sb.append("\n          <li>").append(link);
                any = true;
            } else if (level.equals("3") && any) {
                sb.append(openH3 ? "" : "<ol>").append("<li>").append(link).append("</li>");
                openH3 = true;
            }
        }
        if (openH3) {
            sb.append("</ol>");
        }
        if (any) {
            sb.append("</li>");
        }
        return any ? sb.append("\n        </ol>\n      ").toString() : "";
    }

    /** One entry per section with id: title, page, anchor and plain text. */
    private static void searchEntries(Page page, String content, StringBuilder index) {
        Matcher m = HEADING.matcher(content);
        List<int[]> bounds = new ArrayList<>();
        List<String[]> heads = new ArrayList<>();
        while (m.find()) {
            bounds.add(new int[] {m.start(), m.end()});
            heads.add(new String[] {m.group(2), plain(m.group(3))});
        }
        for (int i = 0; i < heads.size(); i++) {
            int end = i + 1 < bounds.size() ? bounds.get(i + 1)[0] : content.length();
            String text = plain(content.substring(bounds.get(i)[1], end));
            if (text.length() > 2000) {
                text = text.substring(0, 2000);
            }
            index.append("\n{\"t\":").append(json(heads.get(i)[1])).append(",\"p\":").append(json(page.name()))
                    .append(",\"n\":").append(json(page.title())).append(",\"a\":").append(json(heads.get(i)[0]))
                    .append(",\"x\":").append(json(text)).append("},");
        }
    }

    /** Text without tags and entities, whitespace collapsed. */
    static String plain(String html) {
        String text = html.replaceAll("(?s)<script.*?</script>", " ").replaceAll("(?s)<[^>]+>", " ")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&nbsp;", " ")
                .replace("&amp;", "&");
        return text.replaceAll("\\s+", " ").strip();
    }

    /** JSON string literal, safe inside a script ({@code </} is escaped). */
    static String json(String text) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '/' -> sb.append(sb.length() > 0 && sb.charAt(sb.length() - 1) == '<' ? "\\/" : "/");
                default -> {
                    if (c < 0x20 || c == '\u2028' || c == '\u2029') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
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
                        throw new IllegalArgumentException(sourceName + ": unknown snippet '" + m.group(2)
                                + "'; available: " + snippets.keySet());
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
        return normalizeNewlines(sb.toString());
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // --- Snippets: real calls against the demo database --------------------------------------------

    private record Call(int exitCode, String out, String err) {
    }

    private static Call cli(String... args) {
        var out = new StringWriter();
        var err = new StringWriter();
        // without colors: picocli would add ANSI codes on some systems (e.g. Windows runners)
        int exit = Main.commandLine(new PrintWriter(out, true), new PrintWriter(err, true))
                .setColorScheme(CommandLine.Help.defaultColorScheme(CommandLine.Help.Ansi.OFF))
                .execute(args);
        return new Call(exit, out.toString(), err.toString());
    }

    /**
     * Snippets per language: the calls run in German and in English (messages, help, report); the
     * German ones in the work folder itself (the slide screenshots come from there too).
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
        // fixed values for user and host in the report, independent of the generating machine
        System.setProperty(RunEnvironment.USER_PROPERTY, "MUSTER\\mmuster");
        System.setProperty(RunEnvironment.HOST_PROPERTY, "PC-4711");
        String exitCode = english ? "\nExit code: " : "\nExit-Code: ";
        // own in-memory databases per language
        String db = english ? "docs_en_" : "docs_";
        Path examples = root.resolve("examples");
        Path config = Files.copy(examples.resolve("monthly-report.json"), work.resolve("monthly-report.json"));
        Files.copy(examples.resolve("MonthlyReport_Template.pptx"), work.resolve("MonthlyReport_Template.pptx"));
        Files.copy(examples.resolve("colors.json"), work.resolve("colors.json"));
        Files.copy(examples.resolve("sample-risk.xlsx"), work.resolve("sample-risk.xlsx"));
        Files.copy(examples.resolve("sample-annual-returns.csv"), work.resolve("sample-annual-returns.csv"));
        Files.copy(examples.resolve("Disclaimer.pptx"), work.resolve("Disclaimer.pptx"));
        Path excelConfig = Files.copy(examples.resolve("risk-report.json"), work.resolve("risk-report.json"));
        Files.copy(examples.resolve("RiskReport_Template.xlsx"), work.resolve("RiskReport_Template.xlsx"));
        Path wordConfig = Files.copy(examples.resolve("factsheet.json"), work.resolve("factsheet.json"));
        Files.copy(examples.resolve("Factsheet_Template.docx"), work.resolve("Factsheet_Template.docx"));
        copyTree(examples.resolve("library"), work.resolve("library"));
        Path logos = Files.createDirectories(work.resolve("logos"));
        for (String logo : List.of("F001.svg", "F002.svg")) {
            Files.copy(examples.resolve("logos").resolve(logo), logos.resolve(logo));
        }
        String script = examples.resolve("sample-database.sql").toString().replace('\\', '/');
        Path datasources = Files.writeString(work.resolve("datasources.json"), """
                { "datasources": [
                  { "id": "funddata", "jdbcUrl": "jdbc:h2:mem:%2$sfunddata;INIT=RUNSCRIPT FROM '%1$s'" },
                  { "id": "risk", "type": "excel", "file": { "path": "sample-risk.xlsx" } },
                  { "id": "returns", "type": "csv",
                    "file": { "path": "sample-annual-returns.csv", "table": "annual_returns" } },
                  { "id": "targets", "type": "inline", "tables": { "targets": {
                    "columns": ["fund", "share_class", "target", "sri"],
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
        Call dry = cli("validate", "-c", c, "-d", d, "--queries", "-p", "asOfDate=" + AS_OF_DATE, "-p", "fundId=" + FUND);
        s.put("validate-queries", dry.out() + exitCode + dry.exitCode());
        s.put("help-test-connection", cli("test-connection", "--help").out());
        s.put("test-connection", cli("test-connection", "-d", d).out());
        s.put("help-library", cli("library", "--help").out());
        s.put("library-list", cli("library", "list", "-d", d).out());
        s.put("library-show", cli("library", "show", "-d", d, "funds/key-figures").out());
        s.put("library-check", cli("library", "check", "-d", d).out());

        Call run = cli("run", "-c", c, "-d", d, "-p", "asOfDate=" + AS_OF_DATE, "-p", "fundId=" + FUND);
        if (run.exitCode() > 1) {
            throw new IllegalStateException("Demo-Lauf fehlgeschlagen (" + run.exitCode() + "): " + run.out() + run.err());
        }
        s.put("run", run.out() + exitCode + run.exitCode());

        Call invalid = cli("run", "-c", c, "-d", d, "-p", "asOfDate=31.13.2026");
        s.put("run-invalid", invalid.err() + exitCode + invalid.exitCode());

        Path report = work.resolve("MonthlyReport_" + FUND + "_2026-10-31" + PptUpdater.REPORT_SUFFIX);
        s.put("report-json", Files.readString(report, StandardCharsets.UTF_8));

        s.replaceAll((k, v) -> normalize(v, work, root));
        return s;
    }

    /** Makes the output independent of machine, directory and run time. */
    static String normalize(String text, Path work, Path root) {
        return normalize(text, List.of(work.toAbsolutePath().toString(), realPath(work).toString()),
                root.resolve("examples").toString(), java.io.File.separator);
    }

    /**
     * As above, with paths as text (testable for Windows paths on other systems too).
     *
     * @param workPaths spellings of the work folder (absolute and resolved)
     * @param separator path separator of the system
     */
    static String normalize(String text, List<String> workPaths, String examples, String separator) {
        String t = normalizeNewlines(text);
        for (String path : workPaths) {
            // in the JSON report Windows paths have doubled backslashes
            String jsonPath = path.replace("\\", "\\\\");
            t = t.replace(jsonPath + "\\\\", "").replace(path + separator, "")
                    .replace(path.replace('\\', '/') + "/", "").replace(jsonPath, ".").replace(path, ".");
        }
        t = t.replace(examples.replace("\\", "\\\\") + "\\\\", "examples/").replace(examples + separator, "examples/");
        t = t.replaceAll("\\((\\d+) ms\\)", "(850 ms)");
        // the total duration is at the top level of the JSON (2 spaces), binding durations deeper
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

    /** Renders template and result of the demo run as PNG per slide (needs LibreOffice Impress). */
    private static void screenshots(Path root, Path work) throws Exception {
        String soffice = System.getenv().getOrDefault("SOFFICE", "soffice");
        Path images = Files.createDirectories(root.resolve("docs/images"));
        Path pdfDir = Files.createDirectories(work.resolve("pdf"));
        Path profile = work.resolve("lo-profile");

        Map<String, Path> decks = Map.of(
                "template", work.resolve("MonthlyReport_Template.pptx"),
                "result", work.resolve("MonthlyReport_" + FUND + "_2026-10-31.pptx"));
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

    /** Takes over the screenshots of the UI tests as {@code docs/images/ui-<name>.png}. */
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

    /** Copies a folder including subfolders (e.g. the query library). */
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
