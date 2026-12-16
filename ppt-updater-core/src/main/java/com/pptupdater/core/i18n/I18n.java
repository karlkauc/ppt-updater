package com.pptupdater.core.i18n;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Sprache von Meldungen, Kommandozeile und Oberfläche. Texte stehen im Code auf Deutsch und werden mit {@link #tr}
 * übersetzt; die englischen Entsprechungen liegen je Modul in {@code i18n/<modul>-en.txt} (Paare aus {@code de: …}
 * und {@code en: …}). Fehlt eine Übersetzung, bleibt der deutsche Text stehen ({@code I18nTest} verhindert das).
 * Without a call to {@link #use} the system property {@value #PROPERTY} applies, otherwise the system language
 * (German for a German system, English otherwise).
 */
public final class I18n {

    /** Gewählte Sprache; {@link #SYSTEM} folgt der Sprache von Windows (Deutsch, sonst Englisch). */
    public enum Language {
        SYSTEM, GERMAN, ENGLISH;

        /** Tatsächliche Sprache: Deutsch oder Englisch. */
        public Language resolved() {
            if (this != SYSTEM) {
                return this;
            }
            return Locale.getDefault().getLanguage().equals("de") ? GERMAN : ENGLISH;
        }
    }

    /** Systemeigenschaft für Tests und Aufrufe von Hand: {@code de}, {@code en} oder {@code system}. */
    public static final String PROPERTY = "pptupdater.language";
    /** Übersetzungen je Modul (fehlende Module, z. B. die Oberfläche in der Kommandozeile, werden übersprungen). */
    static final java.util.List<String> RESOURCES = java.util.List.of("/com/pptupdater/core/i18n/core-en.txt",
            "/com/pptupdater/cli/i18n/cli-en.txt", "/com/pptupdater/ui/i18n/ui-en.txt");

    private static volatile Map<String, String> english;
    private static volatile Language current = initial();

    private I18n() {
    }

    /** Initial language: the system property {@value #PROPERTY}, otherwise the system language. */
    private static Language initial() {
        String forced = System.getProperty(PROPERTY);
        return (forced == null ? Language.SYSTEM : parse(forced).orElse(Language.SYSTEM)).resolved();
    }

    /** Legt die Sprache fest; die Systemeigenschaft {@value #PROPERTY} hat Vorrang. */
    public static void use(Language language) {
        String forced = System.getProperty(PROPERTY);
        Language chosen = forced == null || forced.isBlank() ? language : parse(forced).orElse(Language.SYSTEM);
        current = (chosen == null ? Language.SYSTEM : chosen).resolved();
    }

    /**
     * Sprache aus einem Kürzel ({@code de}, {@code en}, {@code system}, auch {@code deutsch}/{@code english});
     * leer bei unbekanntem Kürzel.
     */
    public static java.util.Optional<Language> parse(String code) {
        if (code == null) {
            return java.util.Optional.empty();
        }
        return switch (code.strip().toLowerCase(Locale.ROOT)) {
            case "de", "deutsch", "german" -> java.util.Optional.of(Language.GERMAN);
            case "en", "englisch", "english" -> java.util.Optional.of(Language.ENGLISH);
            case "system", "" -> java.util.Optional.of(Language.SYSTEM);
            default -> java.util.Optional.empty();
        };
    }

    /** Sprache ohne Rücksicht auf die Systemeigenschaft setzen (Tests, Dokumentationsgenerator). */
    public static void force(Language language) {
        current = language.resolved();
    }

    public static Language current() {
        return current;
    }

    public static boolean english() {
        return current == Language.ENGLISH;
    }

    /**
     * Übersetzt einen deutschen Text. Mit Argumenten wird er anschließend wie {@link String#format} befüllt
     * ({@code %s}, {@code %d}; ein Prozentzeichen dann als {@code %%}).
     */
    public static String tr(String german, Object... args) {
        String text = german;
        if (english()) {
            text = table().getOrDefault(german, german);
        }
        return args.length == 0 ? text : String.format(Locale.ROOT, text, args);
    }

    /** Alle englischen Übersetzungen (deutscher Text → englischer Text). */
    public static Map<String, String> table() {
        Map<String, String> t = english;
        if (t == null) {
            Map<String, String> all = new LinkedHashMap<>();
            for (String resource : RESOURCES) {
                try (InputStream in = I18n.class.getResourceAsStream(resource)) {
                    if (in != null) {
                        all.putAll(parse(in));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(resource + ": " + e.getMessage(), e);
                }
            }
            t = Map.copyOf(all);
            english = t;
        }
        return t;
    }

    /** Liest Paare aus {@code de: …}/{@code en: …}; {@code \n} steht für einen Zeilenumbruch. */
    public static Map<String, String> parse(InputStream in) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        String german = null;
        int number = 0;
        while ((line = reader.readLine()) != null) {
            number++;
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("de: ")) {
                if (german != null) {
                    throw new IOException("Zeile " + number + ": „en:“ fehlt nach „de: " + german + "“");
                }
                german = unescape(line.substring(4));
            } else if (line.startsWith("en: ") && german != null) {
                if (result.put(german, unescape(line.substring(4))) != null) {
                    throw new IOException("Zeile " + number + ": doppelt: " + german);
                }
                german = null;
            } else {
                throw new IOException("Zeile " + number + ": erwartet „de: “ oder „en: “: " + line);
            }
        }
        if (german != null) {
            throw new IOException("Am Ende fehlt „en:“ für: " + german);
        }
        return result;
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}
