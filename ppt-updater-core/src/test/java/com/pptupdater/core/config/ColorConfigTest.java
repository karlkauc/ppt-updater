package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ColorConfigTest {

    @TempDir
    Path dir;

    private static final ColorConfig CI = new ColorConfig(Map.of("ci-blau", "#003366", "ci-grau", "8c8c8c"),
            List.of("ci-grau", "00FF00"), Map.of("Benchmark", "ci-grau"), Map.of());

    @Test
    void resolvesNamesAndHexValues() {
        assertThat(CI.resolve("ci-blau")).contains("003366");
        assertThat(CI.resolve("CI-Blau")).contains("003366");
        assertThat(CI.resolve("#c00000")).contains("C00000");
        assertThat(CI.resolve("ci-lila")).isEmpty();
        assertThat(CI.effectivePalette()).containsExactly("8C8C8C", "00FF00");
        assertThatThrownBy(() -> CI.require("ci-lila")).hasMessage("Farbe 'ci-lila' ist nicht in farben.json definiert");
        assertThatThrownBy(() -> CI.require("12")).hasMessageContaining("kein Wert wie C00000");
    }

    @Test
    void bindingMapGoesFirstAndIgnoresCase() {
        assertThat(CI.lookup("benchmark", Map.of(), CI.series())).contains("8C8C8C");
        assertThat(CI.lookup("Benchmark", Map.of("Benchmark", "ci-blau"), CI.series())).contains("003366");
        assertThat(CI.lookup("Fonds", Map.of(), CI.series())).isEmpty();
    }

    @Test
    void presentationColorsExtendAndOverrideCentralOnes() {
        var own = new ColorConfig(Map.of("ci-blau", "112233", "fonds-a", "AABBCC"), List.of(),
                Map.of("Benchmark", "fonds-a", "Fonds A", "ci-grau"), Map.of("Aktien", "ci-blau"));
        ColorConfig merged = CI.merge(own);
        assertThat(merged.resolve("ci-blau")).contains("112233");
        assertThat(merged.resolve("ci-grau")).contains("8C8C8C");
        assertThat(merged.effectivePalette()).as("leere Palette übernimmt die zentrale").containsExactly("8C8C8C",
                "00FF00");
        assertThat(merged.lookup("Benchmark", Map.of(), merged.series())).contains("AABBCC");
        assertThat(merged.lookup("Fonds A", Map.of(), merged.series())).contains("8C8C8C");
        assertThat(CI.merge(new ColorConfig(null, List.of("ci-blau"), null, null)).effectivePalette())
                .containsExactly("003366");
        assertThat(CI.merge(null)).isSameAs(CI);
        // eigene Angaben dürfen zentrale Namen verwenden
        assertThat(own.problems(merged)).isEmpty();
        assertThat(new ColorConfig(null, List.of("ci-lila"), null, null).problems(merged))
                .singleElement().asString().contains("ci-lila");
    }

    @Test
    void reportsProblems() {
        var broken = new ColorConfig(Map.of("ci-blau", "blau", "1x", "000000"), List.of("ci-rot"), Map.of(), Map.of());
        assertThat(broken.problems()).hasSize(3).anyMatch(p -> p.startsWith("'palette': Farbe 'ci-rot'"));
        assertThat(CI.problems()).isEmpty();
    }

    @Test
    void loadsColorsNextToDataSourcesAndKeepsThemOutOfTheFile() throws Exception {
        Path ds = Files.writeString(dir.resolve("datasources.json"), "{ \"datasources\": [] }");
        Files.writeString(dir.resolve("farben.json"), """
                { "colors": { "ci-blau": "003366", "ci-rot": "C00000" }, "series": { "Benchmark": "ci-rot" } }""");
        ConfigLoader loader = new ConfigLoader();
        DataSourcesConfig config = loader.loadDataSources(ds);
        assertThat(config.colors().colors().keySet()).containsExactly("ci-blau", "ci-rot");
        assertThat(config.colors().effectivePalette()).containsExactly("003366", "C00000");
        assertThat(loader.mapper().writeValueAsString(config)).doesNotContain("colors");

        Files.writeString(dir.resolve("farben.json"), "{ \"colors\": { \"ci-blau\": \"blau\" } }");
        assertThatThrownBy(() -> loader.loadDataSources(ds)).isInstanceOf(ConfigException.class);
        Files.delete(dir.resolve("farben.json"));
        assertThat(loader.loadDataSources(ds).colors()).isEqualTo(ColorConfig.EMPTY);
    }

    @Test
    void styleRulesAcceptColorNames() {
        StyleRule rule = StyleRule.parse("value < 0: color=ci-blau, fill=FFC7CE");
        assertThat(rule.color()).isEqualTo("ci-blau");
        assertThat(rule.resolve(CI).color()).isEqualTo("003366");
        assertThatThrownBy(() -> rule.resolve(ColorConfig.EMPTY)).hasMessageContaining("nicht in farben.json");
    }
}
