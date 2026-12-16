package com.pptupdater.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.pptupdater.cli.ExitCodes;
import com.pptupdater.cli.Main;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ChartMapping;
import com.pptupdater.core.config.DataSourceConfig;
import com.pptupdater.core.config.ParameterType;
import com.pptupdater.core.config.PresentationConfig;
import com.pptupdater.core.run.BindingStatus;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

/**
 * Keeps the documentation up to date: if this test fails, a feature is not described or the generated site
 * in {@code docs/} is outdated ({@code ./gradlew docs}).
 */
class DocsTest {

    private static final Path ROOT = Path.of(System.getProperty("project.root", ".."));
    private static final Set<String> STANDARD_OPTIONS = Set.of("--help", "--version");

    static Stream<String> languages() {
        return DocsGenerator.LANGUAGES.stream();
    }

    private static String source(String name) throws Exception {
        return Files.readString(ROOT.resolve(DocsGenerator.SITE + name + ".html"), StandardCharsets.UTF_8);
    }

    private static Map<String, String> site;

    /** The site as the generator would write it now (generated once for all tests). */
    private static synchronized Map<String, String> site() throws Exception {
        if (site == null) {
            site = DocsGenerator.generateHtml(ROOT);
        }
        return site;
    }

    @Test
    void generatedPagesAreUpToDate() throws Exception {
        var expected = site();
        for (var page : expected.entrySet()) {
            String actual = Files.readString(ROOT.resolve("docs").resolve(page.getKey()), StandardCharsets.UTF_8);
            if (!actual.equals(page.getValue())) {
                // Zum Vergleichen: erwartete Fassung ablegen
                Path expectedFile = ROOT.resolve("ppt-updater-docs/build/docs-expected").resolve(page.getKey());
                Files.createDirectories(expectedFile.getParent());
                Files.writeString(expectedFile, page.getValue(), StandardCharsets.UTF_8);
            }
            assertThat(actual)
                    .as("docs/%s is outdated: run ./gradlew docs and commit the result.", page.getKey())
                    .isEqualTo(page.getValue());
        }
        // no pages left over from renamed or removed pages
        for (String lang : DocsGenerator.LANGUAGES) {
            try (Stream<Path> files = Files.list(ROOT.resolve("docs").resolve(lang))) {
                assertThat(files.map(f -> lang + "/" + f.getFileName()).toList())
                        .as("docs/%s: run ./gradlew docs", lang).allMatch(expected::containsKey);
            }
        }
        try (Stream<Path> files = Files.list(ROOT.resolve("docs"))) {
            assertThat(files.filter(f -> f.toString().endsWith(".html")).map(f -> f.getFileName().toString()))
                    .as("docs/: only the generated start page").containsExactly("index.html");
        }
    }

    @ParameterizedTest
    @MethodSource("languages")
    void everyCommandAndOptionIsDescribed(String lang) throws Exception {
        String doc = source(lang);
        var cli = Main.commandLine(new PrintWriter(new StringWriter()), new PrintWriter(new StringWriter()));
        List<String> missing = new ArrayList<>();
        for (var sub : cli.getSubcommands().entrySet()) {
            if (!doc.contains("id=\"cmd-" + sub.getKey() + "\"")) {
                missing.add("Abschnitt id=\"cmd-" + sub.getKey() + "\"");
            }
            for (var option : sub.getValue().getCommandSpec().options()) {
                String name = option.longestName();
                if (!STANDARD_OPTIONS.contains(name) && !doc.contains("<code>" + name + "</code>")) {
                    missing.add(sub.getKey() + " " + name);
                }
            }
        }
        assertThat(missing).as("Not described in ppt-updater-docs/src/site/%s.html", lang).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("languages")
    void everyConfigurationFieldIsDescribed(String lang) throws Exception {
        String doc = source(lang);
        List<String> missing = new ArrayList<>();
        for (Class<?> type : List.of(PresentationConfig.class, BindingConfig.class, ChartMapping.class,
                DataSourceConfig.class, com.pptupdater.core.config.SeriesConfig.class,
                com.pptupdater.core.config.CheckConfig.class)) {
            for (RecordComponent c : type.getRecordComponents()) {
                if (!doc.contains("<code>" + c.getName() + "</code>")) {
                    missing.add(type.getSimpleName() + "." + c.getName());
                }
            }
        }
        for (Class<? extends Enum<?>> type : List.of(BindingType.class, ParameterType.class,
                com.pptupdater.core.config.SourceType.class)) {
            for (Enum<?> value : type.getEnumConstants()) {
                String json = jsonName(value);
                if (!doc.contains("<code>" + json + "</code>")) {
                    missing.add(type.getSimpleName() + " \"" + json + "\"");
                }
            }
        }
        if (!doc.contains("<code>" + com.pptupdater.core.config.ConfigFormat.FIELD + "</code>")) {
            missing.add("Formatversion " + com.pptupdater.core.config.ConfigFormat.FIELD);
        }
        for (BindingStatus status : BindingStatus.values()) {
            if (!doc.contains("<code>" + status.name() + "</code>")) {
                missing.add("Status " + status.name());
            }
        }
        assertThat(missing).as("Not described in ppt-updater-docs/src/site/%s.html", lang).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("languages")
    void everyExitCodeIsDescribed(String lang) throws Exception {
        String doc = source(lang);
        for (Field f : ExitCodes.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                assertThat(doc).as("Exit code %s (%s) in ppt-updater-docs/src/site/%s.html", f.getName(), f.getInt(null), lang)
                        .contains("<tr><td><code>" + f.getInt(null) + "</code></td>");
            }
        }
    }

    @ParameterizedTest
    @MethodSource("languages")
    void referencedImagesExist(String lang) throws Exception {
        Matcher m = Pattern.compile("src=\"(images/[^\"]+)\"").matcher(source(lang));
        int count = 0;
        while (m.find()) {
            count++;
            assertThat(ROOT.resolve("docs").resolve(m.group(1))).as("screenshot missing (./gradlew docs)").exists();
        }
        assertThat(count).isPositive();
    }

    @Test
    void bothLanguagesHaveSameStructure() throws Exception {
        for (String prefix : DocsGenerator.SOURCES) {
            String de = source(prefix + "de");
            String en = source(prefix + "en");
            assertThat(pageNames(de)).as("pages in %sde/%sen", prefix, prefix).isEqualTo(pageNames(en));
            assertThat(count(de, "<h2 ")).as("<h2> in %sde/%sen", prefix, prefix).isEqualTo(count(en, "<h2 "));
            assertThat(count(de, "<h3 ")).as("<h3> in %sde/%sen", prefix, prefix).isEqualTo(count(en, "<h3 "));
            assertThat(count(de, "<!--@")).as("Marker in %sde/%sen", prefix, prefix).isEqualTo(count(en, "<!--@"));
        }
    }

    private static List<String> pageNames(String source) {
        return Pattern.compile("<!--@page\\s+([\\w-]+)").matcher(source).results().map(r -> r.group(1)).toList();
    }

    /** Every link of the generated site points to an existing file and, with {@code #id}, to an existing id. */
    @Test
    void linksOfTheSitePointToExistingTargets() throws Exception {
        Map<String, String> files = site();
        Pattern link = Pattern.compile("(?:href|src)=\"([^\"]+)\"");
        List<String> broken = new ArrayList<>();
        for (var file : files.entrySet()) {
            if (!file.getKey().endsWith(".html")) {
                continue;
            }
            Path dir = Path.of(file.getKey()).getParent();
            Matcher m = link.matcher(file.getValue());
            while (m.find()) {
                String target = m.group(1);
                if (target.matches("(https?|mailto):.*")) {
                    continue;
                }
                String path = target.contains("#") ? target.substring(0, target.indexOf('#')) : target;
                String id = target.contains("#") ? target.substring(target.indexOf('#') + 1) : null;
                String resolved = path.isEmpty() ? file.getKey()
                        : (dir == null ? Path.of(path) : dir.resolve(path)).normalize().toString().replace('\\', '/');
                String content = files.get(resolved);
                if (content == null && !Files.exists(ROOT.resolve("docs").resolve(resolved))) {
                    broken.add(file.getKey() + " → " + target);
                } else if (id != null && (content == null || !content.contains("id=\"" + id + "\""))) {
                    broken.add(file.getKey() + " → " + target + " (no id)");
                }
            }
        }
        assertThat(broken).as("links without target in docs/").isEmpty();
    }

    /** Das IT-Handbuch nennt alle Exit-Codes, die Formatversion und die Felder zu Benutzer und Rechner. */
    @ParameterizedTest
    @MethodSource("languages")
    void itHandbookCoversOperationsFacts(String lang) throws Exception {
        String doc = source("it-" + lang);
        for (Field f : ExitCodes.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                assertThat(doc).as("Exit code %s in ppt-updater-docs/src/site/it-%s.html", f.getName(), lang)
                        .contains("<tr><td><code>" + f.getInt(null) + "</code></td>");
            }
        }
        for (String field : List.of(com.pptupdater.core.config.ConfigFormat.FIELD, "user", "host", "passwordEnv")) {
            assertThat(doc).as("ppt-updater-docs/src/site/it-%s.html", lang).contains("<code>" + field + "</code>");
        }
    }

    private static long count(String text, String token) {
        return text.split(Pattern.quote(token), -1).length - 1L;
    }

    private static String jsonName(Enum<?> value) throws NoSuchFieldException {
        JsonProperty p = value.getDeclaringClass().getField(value.name()).getAnnotation(JsonProperty.class);
        return p != null ? p.value() : value.name();
    }
}
