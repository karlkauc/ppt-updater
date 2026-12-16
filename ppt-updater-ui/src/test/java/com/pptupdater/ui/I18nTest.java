package com.pptupdater.ui;

import com.pptupdater.core.i18n.I18n;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Jeder Text in {@code tr("…")} (Core, Kommandozeile, Oberfläche) braucht eine englische Übersetzung mit denselben Platzhaltern. */
class I18nTest {

    /** Quellen aller ausgelieferten Module (Tests laufen im Modulordner der Oberfläche). */
    private static final List<Path> SOURCES = List.of(Path.of("src/main/java"),
            Path.of("../ppt-updater-core/src/main/java"), Path.of("../ppt-updater-cli/src/main/java"));
    private static final Pattern CALL = Pattern.compile("\\btr\\(");
    private static final Pattern FORMAT = Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[sdfxXc%n]");

    @AfterEach
    void reset() {
        I18n.force(I18n.Language.GERMAN);
    }

    /** Alle Texte aus {@code tr("…")}-Aufrufen; meldet Aufrufe ohne Zeichenkette als erstes Argument. */
    static Set<String> texts(List<String> problems) throws IOException {
        Set<String> result = new LinkedHashSet<>();
        for (Path root : SOURCES) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                    if (file.getFileName().toString().equals("I18n.java")) {
                        continue;
                    }
                    String src = Files.readString(file);
                    Matcher m = CALL.matcher(src);
                    while (m.find()) {
                        int[] pos = {m.end()};
                        StringBuilder text = new StringBuilder();
                        boolean any = false;
                        while (true) {
                            skipSpace(src, pos);
                            if (pos[0] >= src.length() || src.charAt(pos[0]) != '"') {
                                break;
                            }
                            text.append(literal(src, pos));
                            any = true;
                            skipSpace(src, pos);
                            if (pos[0] < src.length() && src.charAt(pos[0]) == '+') {
                                pos[0]++;
                                continue;
                            }
                            break;
                        }
                        char next = pos[0] < src.length() ? src.charAt(pos[0]) : ' ';
                        if (!any || (next != ',' && next != ')')) {
                            problems.add(file.getFileName() + ":" + line(src, m.start())
                                    + " tr(…) braucht eine feste Zeichenkette als erstes Argument");
                        } else {
                            result.add(text.toString());
                        }
                    }
                }
            }
        }
        return result;
    }

    private static void skipSpace(String s, int[] pos) {
        while (pos[0] < s.length() && Character.isWhitespace(s.charAt(pos[0]))) {
            pos[0]++;
        }
    }

    private static String literal(String s, int[] pos) {
        StringBuilder b = new StringBuilder();
        int i = pos[0] + 1;
        while (s.charAt(i) != '"') {
            char c = s.charAt(i);
            if (c == '\\') {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    default -> b.append(n);
                }
            } else {
                b.append(c);
            }
            i++;
        }
        pos[0] = i + 1;
        return b.toString();
    }

    private static int line(String s, int index) {
        return (int) s.substring(0, index).chars().filter(c -> c == '\n').count() + 1;
    }

    private static List<String> placeholders(String s) {
        List<String> result = new ArrayList<>();
        Matcher m = FORMAT.matcher(s);
        while (m.find()) {
            result.add(m.group().replaceAll("[^sdfxXc%n]", ""));
        }
        return result;
    }

    @Test
    void everyTextHasAnEnglishTranslationWithTheSamePlaceholders() throws IOException {
        List<String> problems = new ArrayList<>();
        Set<String> texts = texts(problems);
        // Hilfetexte der Kommandozeile stehen in Annotationen und werden beim Anzeigen übersetzt
        texts.addAll(com.pptupdater.cli.HelpTranslation.texts());
        Map<String, String> english = I18n.table();
        for (String text : texts) {
            String en = english.get(text);
            if (en == null) {
                problems.add("fehlt in i18n/<modul>-en.txt: " + text.replace("\n", "\\n"));
            } else if (!placeholders(text).equals(placeholders(en))) {
                problems.add("Platzhalter verschieden: " + text.replace("\n", "\\n") + " → " + en);
            }
        }
        for (String unused : english.keySet()) {
            if (!texts.contains(unused)) {
                problems.add("nicht mehr verwendet: " + unused.replace("\n", "\\n"));
            }
        }
        assertThat(problems).isEmpty();
        assertThat(texts).isNotEmpty();
    }

    @Test
    void translatesAndFormats() {
        I18n.force(I18n.Language.GERMAN);
        assertThat(I18n.tr("%d Zeilen", 3)).isEqualTo("3 Zeilen");
        I18n.force(I18n.Language.ENGLISH);
        assertThat(I18n.tr("unbekannter Text")).isEqualTo("unbekannter Text");
    }

    @Test
    void parsesPairsWithEscapes() throws IOException {
        String file = "# Kommentar\n\nde: Zeile 1\\nZeile 2\nen: Line 1\\nLine 2\n";
        Map<String, String> t = I18n.parse(new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)));
        assertThat(t).containsEntry("Zeile 1\nZeile 2", "Line 1\nLine 2");
    }
}
