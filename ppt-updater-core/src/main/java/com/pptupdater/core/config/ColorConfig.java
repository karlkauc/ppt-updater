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
 * Corporate colors from {@code colors.json} (next to {@code datasources.json}), valid for all presentations.
 *
 * <pre>{@code
 * {
 *   "colors":     { "ci-blue": "003366", "ci-orange": "E87722", "ci-gray": "8C8C8C" },
 *   "palette":    [ "ci-blue", "ci-orange", "ci-gray" ],
 *   "series":     { "Benchmark": "ci-gray" },
 *   "categories": { "Equities": "ci-blue", "Bonds": "ci-orange" }
 * }
 * }</pre>
 *
 * Colors are given as a name from {@code colors} or directly as {@code RRGGBB}.
 *
 * @param colors     named colors (name → RRGGBB), in the order of the file
 * @param palette    colors for new chart series in turn; empty = all {@code colors} in their order
 * @param series     fixed color per series name (applies in all charts)
 * @param categories fixed color per category (data points of charts with one series, e.g. pie)
 */
public record ColorConfig(Map<String, String> colors, List<String> palette, Map<String, String> series,
                          Map<String, String> categories) {

    /** File name next to {@code datasources.json}. */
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

    /** true if the text looks like a color name (not like RRGGBB). */
    public static boolean isName(String value) {
        return value != null && !HEX.matcher(value.strip()).matches() && NAME.matcher(value.strip()).matches();
    }

    /** true if the text is a color as RRGGBB (optionally with #). */
    public static boolean isHex(String value) {
        return value != null && HEX.matcher(value.strip()).matches();
    }

    /**
     * Central colors, supplemented or overridden by {@code override} (e.g. the colors of a presentation):
     * named colors and fixed colors per series/category are merged (override wins), a non-empty
     * palette of override replaces the central one.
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

    /** true if nothing is defined. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isEmpty() {
        return colors.isEmpty() && palette.isEmpty() && series.isEmpty() && categories.isEmpty();
    }

    /** Color as RRGGBB (upper case) for a name or an RRGGBB value; empty if unknown. */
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

    /** Like {@link #resolve}, but with an error if the color is unknown. */
    public String require(String value) {
        return resolve(value).orElseThrow(() -> new IllegalArgumentException(isName(value)
                ? tr("Farbe '%s' ist nicht in %s definiert", value, FILE_NAME)
                : tr("Farbe '%s' ist kein Wert wie C00000 (RRGGBB) und kein Farbname", value)));
    }

    /** Colors for new chart series (RRGGBB) in their order. */
    public List<String> effectivePalette() {
        List<String> source = palette.isEmpty() ? List.copyOf(colors.keySet()) : palette;
        List<String> result = new ArrayList<>();
        source.forEach(p -> resolve(p).ifPresent(result::add));
        return result;
    }

    /**
     * Color for a name from a mapping (series or category): first exact, then ignoring case.
     *
     * @param primary mapping checked first (e.g. that of the binding), may be empty
     * @param fallback mapping checked afterwards (e.g. from {@code colors.json})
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

    /** Errors in the file (invalid values, unknown names); empty if everything is fine. */
    public List<String> problems() {
        return problems(this);
    }

    /**
     * Errors of these settings; color names in palette and mappings are resolved against {@code context} (e.g. the
     * central and own colors together).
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
