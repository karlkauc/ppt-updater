package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * CI-Farben aus {@code colors.json} (neben der {@code datasources.json}), gültig für alle Präsentationen.
 *
 * <pre>{@code
 * {
 *   "colors":     { "ci-blue": "003366", "ci-orange": "E87722", "ci-gray": "8C8C8C" },
 *   "palette":    [ "ci-blue", "ci-orange", "ci-gray" ],
 *   "series":     { "Benchmark": "ci-gray" },
 *   "categories": { "Aktien": "ci-blue", "Anleihen": "ci-orange" }
 * }
 * }</pre>
 *
 * Farben werden als Name aus {@code colors} oder direkt als {@code RRGGBB} angegeben.
 *
 * @param colors     benannte Farben (Name → RRGGBB), Reihenfolge wie in der Datei
 * @param palette    Farben für neue Chart-Reihen der Reihe nach; leer = alle {@code colors} in ihrer Reihenfolge
 * @param series     feste Farbe je Reihenname (gilt in allen Charts)
 * @param categories feste Farbe je Kategorie (Datenpunkte von Charts mit einer Reihe, z. B. Torte)
 */
public record ColorConfig(Map<String, String> colors, List<String> palette, Map<String, String> series,
                          Map<String, String> categories) {

    /** Dateiname neben der {@code datasources.json}. */
    public static final String FILE_NAME = "colors.json";
    /** Former German file name, still read when there is no {@value #FILE_NAME}. */
    public static final String LEGACY_FILE_NAME = "farben.json";

    public static final ColorConfig EMPTY = new ColorConfig(null, null, null, null);

    private static final Pattern HEX = Pattern.compile("#?[0-9A-Fa-f]{6}");
    private static final Pattern NAME = Pattern.compile("[A-Za-z][\\w-]*");

    public ColorConfig {
        colors = ordered(colors);
        palette = palette == null ? List.of() : List.copyOf(palette);
        series = ordered(series);
        categories = ordered(categories);
    }

    private static Map<String, String> ordered(Map<String, String> map) {
        return map == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }

    /** true, wenn der Text wie ein Farbname aussieht (nicht wie RRGGBB). */
    public static boolean isName(String value) {
        return value != null && !HEX.matcher(value.strip()).matches() && NAME.matcher(value.strip()).matches();
    }

    /** true, wenn der Text eine Farbe als RRGGBB (optional mit #) ist. */
    public static boolean isHex(String value) {
        return value != null && HEX.matcher(value.strip()).matches();
    }

    /**
     * Zentrale Farben, ergänzt bzw. übersteuert durch {@code override} (z. B. die Farben einer Präsentation):
     * benannte Farben und feste Farben je Reihe/Kategorie werden zusammengeführt (override gewinnt), eine nicht
     * leere Palette von override ersetzt die zentrale.
     */
    public ColorConfig merge(ColorConfig override) {
        if (override == null || override.isEmpty()) {
            return this;
        }
        Map<String, String> mergedColors = new LinkedHashMap<>(colors);
        mergedColors.putAll(override.colors());
        Map<String, String> mergedSeries = new LinkedHashMap<>(series);
        mergedSeries.putAll(override.series());
        Map<String, String> mergedCategories = new LinkedHashMap<>(categories);
        mergedCategories.putAll(override.categories());
        return new ColorConfig(mergedColors, override.palette().isEmpty() ? palette : override.palette(),
                mergedSeries, mergedCategories);
    }

    /** true, wenn nichts festgelegt ist. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isEmpty() {
        return colors.isEmpty() && palette.isEmpty() && series.isEmpty() && categories.isEmpty();
    }

    /** Farbe als RRGGBB (Großbuchstaben) für einen Namen oder einen RRGGBB-Wert; leer, wenn unbekannt. */
    public Optional<String> resolve(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String v = value.strip();
        if (isHex(v)) {
            return Optional.of(v.replace("#", "").toUpperCase(Locale.ROOT));
        }
        String named = colors.get(v);
        if (named == null) {
            named = colors.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(v)).map(Map.Entry::getValue)
                    .findFirst().orElse(null);
        }
        return named != null && isHex(named) ? Optional.of(named.strip().replace("#", "").toUpperCase(Locale.ROOT))
                : Optional.empty();
    }

    /** Wie {@link #resolve}, aber mit Fehler, wenn die Farbe unbekannt ist. */
    public String require(String value) {
        return resolve(value).orElseThrow(() -> new IllegalArgumentException(isName(value)
                ? tr("Farbe '%s' ist nicht in %s definiert", value, FILE_NAME)
                : tr("Farbe '%s' ist kein Wert wie C00000 (RRGGBB) und kein Farbname", value)));
    }

    /** Farben für neue Chart-Reihen (RRGGBB) in ihrer Reihenfolge. */
    public List<String> effectivePalette() {
        List<String> source = palette.isEmpty() ? List.copyOf(colors.keySet()) : palette;
        List<String> result = new ArrayList<>();
        source.forEach(p -> resolve(p).ifPresent(result::add));
        return result;
    }

    /**
     * Farbe für einen Namen aus einer Zuordnung (Reihe oder Kategorie): erst genau, dann ohne Groß-/Kleinschreibung.
     *
     * @param primary zuerst geprüfte Zuordnung (z. B. die des Bindings), darf leer sein
     * @param fallback danach geprüfte Zuordnung (z. B. aus {@code colors.json})
     */
    public Optional<String> lookup(String name, Map<String, String> primary, Map<String, String> fallback) {
        if (name == null) {
            return Optional.empty();
        }
        for (Map<String, String> map : List.of(primary == null ? Map.<String, String>of() : primary,
                fallback == null ? Map.<String, String>of() : fallback)) {
            String value = map.get(name);
            if (value == null) {
                value = map.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name.strip()))
                        .map(Map.Entry::getValue).findFirst().orElse(null);
            }
            if (value != null) {
                return Optional.of(require(value));
            }
        }
        return Optional.empty();
    }

    /** Fehler in der Datei (ungültige Werte, unbekannte Namen); leer, wenn alles passt. */
    public List<String> problems() {
        return problems(this);
    }

    /**
     * Fehler dieser Angaben; Farbnamen in Palette und Zuordnungen werden gegen {@code context} aufgelöst (z. B. die
     * zentralen und eigenen Farben zusammen).
     */
    public List<String> problems(ColorConfig context) {
        List<String> problems = new ArrayList<>();
        colors.forEach((name, value) -> {
            if (!NAME.matcher(name).matches() || isHex(name)) {
                problems.add(tr("'colors': Name '%s' ungültig (Buchstaben, Ziffern, - und _, beginnend mit einem "
                        + "Buchstaben)", name));
            }
            if (!isHex(value)) {
                problems.add(tr("'colors': '%s' = '%s' ist kein Wert wie C00000 (RRGGBB)", name, value));
            }
        });
        for (String p : palette) {
            context.check("palette", p, problems);
        }
        series.forEach((name, value) -> context.check("series", value, problems));
        categories.forEach((name, value) -> context.check("categories", value, problems));
        return problems;
    }

    private void check(String field, String value, List<String> problems) {
        try {
            require(value);
        } catch (IllegalArgumentException e) {
            problems.add("'" + field + "': " + e.getMessage());
        }
    }
}
