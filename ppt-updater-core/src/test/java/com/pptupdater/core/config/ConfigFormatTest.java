package com.pptupdater.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFormatTest {

    private static final Path EXAMPLES = Path.of("..", "examples");

    private final ConfigLoader loader = new ConfigLoader();

    @TempDir
    Path dir;

    @Test
    void filesWithoutVersionAreReadAsVersionOne() throws Exception {
        Path file = dir.resolve("colors.json");
        Files.writeString(file, "{ \"colors\" : { \"blau\" : \"2E86AB\" } }");
        assertThat(loader.loadColors(file).colors()).containsEntry("blau", "2E86AB");
    }

    @Test
    void newerVersionIsRejectedWithClearMessage() throws Exception {
        Path file = dir.resolve("colors.json");
        Files.writeString(file, "{ \"formatVersion\" : 2, \"colors\" : { } }");
        assertThatThrownBy(() -> loader.loadColors(file)).isInstanceOf(ConfigException.class)
                .hasMessageContaining("neueren Version von PPT Updater").hasMessageContaining("Format 2")
                .hasMessageContaining("unterstützt bis 1");
    }

    @Test
    void invalidVersionIsRejected() throws Exception {
        Path file = dir.resolve("colors.json");
        Files.writeString(file, "{ \"formatVersion\" : \"eins\" }");
        assertThatThrownBy(() -> loader.loadColors(file)).isInstanceOf(ConfigException.class)
                .hasMessageContaining("Ungültige Formatversion 'eins'");
    }

    @Test
    void versionIsOnlyAllowedAtTopLevel() throws Exception {
        Path file = dir.resolve("datasources.json");
        Files.writeString(file, "{ \"datasources\" : [ { \"id\" : \"a\", \"formatVersion\" : 1 } ] }");
        assertThatThrownBy(() -> loader.loadDataSources(file)).isInstanceOf(ConfigException.class)
                .hasMessageContaining("Unbekanntes Feld 'formatVersion'");
    }

    @Test
    void savingWritesVersionFirstAndRoundTrips() throws Exception {
        var original = loader.loadPresentation(EXAMPLES.resolve("monthly-report.json")).config();
        Path file = dir.resolve("kopie.json");
        loader.savePresentation(original, file);

        assertThat(Files.readString(file)).startsWith("{\n  \"formatVersion\" : 1,\n  \"name\" : ");
        assertThat(loader.loadPresentation(file).config()).isEqualTo(original);
    }

    @Test
    void exampleFilesCarryTheCurrentVersion() throws Exception {
        for (String name : List.of("monthly-report.json", "datasources.json", "datasources-demo.json", "colors.json")) {
            var tree = loader.mapper().readTree(EXAMPLES.resolve(name).toFile());
            assertThat(tree.get(ConfigFormat.FIELD).asInt()).as(name).isEqualTo(ConfigFormat.CURRENT);
        }
    }

    @Test
    void olderVersionsAreMigratedStepByStep() throws Exception {
        // Gerüst für künftige Formatänderungen: Version 1 → 2 benennt ein Feld um, 2 → 3 ergänzt eins
        var format = new ConfigFormat(3, List.of(
                new ConfigFormat.Migration(ColorConfig.class, 2, tree -> tree.put("schritt2", true)),
                new ConfigFormat.Migration(ColorConfig.class, 1, tree -> tree.set("farben", tree.remove("colors"))),
                new ConfigFormat.Migration(PresentationConfig.class, 1, tree -> tree.put("falscherTyp", true))));
        ObjectNode tree = (ObjectNode) loader.mapper().readTree("{ \"colors\" : { } }");

        ObjectNode migrated = format.migrate(tree, ColorConfig.class, format.versionOf(tree, "test"));

        assertThat(migrated.has("colors")).isFalse();
        assertThat(migrated.has("farben")).isTrue();
        assertThat(migrated.get("schritt2").asBoolean()).isTrue();
        assertThat(migrated.has("falscherTyp")).isFalse();
        assertThat(migrated.get(ConfigFormat.FIELD).asInt()).isEqualTo(3);
    }
}
