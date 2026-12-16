package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Liest und schreibt die JSON-Konfiguration. Unbekannte Felder sind ein Fehler, damit Tippfehler auffallen. */
public final class ConfigLoader {

    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            // Gespeicherte Dateien ohne leere Felder, damit sie lesbar bleiben
            .defaultPropertyInclusion(JsonInclude.Value.construct(JsonInclude.Include.NON_EMPTY,
                    JsonInclude.Include.NON_EMPTY))
            .addHandler(new ConfigFormat.FieldHandler())
            .build();

    private final ConfigFormat format = ConfigFormat.DEFAULT;

    /** Liest eine Präsentationskonfiguration, ohne sie zu validieren. */
    public LoadedPresentation loadPresentation(Path file) throws ConfigException {
        return new LoadedPresentation(read(file, PresentationConfig.class), file);
    }

    /** Liest die zentrale Datenquellen-Datei, ohne sie zu validieren. */
    public DataSourcesConfig loadDataSources(Path file) throws ConfigException {
        // own JDBC drivers from the folder "drivers" next to the file
        com.pptupdater.core.data.DriverFolder.load(com.pptupdater.core.data.DriverFolder.besides(file));
        return read(file, DataSourcesConfig.class).withColors(loadColors(colorsFile(file)))
                .withBaseDir(file.toAbsolutePath().getParent())
                .withLibrary(loadLibrary(librariesFile(file)));
    }

    /** {@code libraries.json} (or the former {@code libraries.json}) next to the data sources file. */
    public static Path librariesFile(Path dataSourcesFile) {
        return com.pptupdater.core.io.LegacyNames.resolve(dataSourcesFile.toAbsolutePath().getParent(),
                com.pptupdater.core.library.LibrariesConfig.FILE_NAME,
                com.pptupdater.core.library.LibrariesConfig.LEGACY_FILE_NAME);
    }

    /**
     * Liest die Liste der Abfrage-Bibliotheken und prüft sie; ohne Datei gilt der Ordner {@code bibliothek} daneben.
     * Die Abfragen selbst werden erst beim ersten Zugriff gelesen.
     */
    public com.pptupdater.core.library.QueryLibrary loadLibrary(Path file) throws ConfigException {
        Path dir = file.toAbsolutePath().getParent();
        return com.pptupdater.core.library.QueryLibrary.of(loadLibraries(file), dir);
    }

    /** Liest {@code libraries.json}; ohne Datei die Standard-Bibliothek. */
    public com.pptupdater.core.library.LibrariesConfig loadLibraries(Path file) throws ConfigException {
        if (!Files.exists(file)) {
            return com.pptupdater.core.library.LibrariesConfig.defaultFor(file.toAbsolutePath().getParent());
        }
        var config = read(file, com.pptupdater.core.library.LibrariesConfig.class);
        List<String> problems = config.problems();
        if (!problems.isEmpty()) {
            throw new ConfigException(file.toString(), problems);
        }
        return config;
    }

    /** {@code colors.json} (or the former {@code colors.json}) next to the data sources file. */
    public static Path colorsFile(Path dataSourcesFile) {
        return com.pptupdater.core.io.LegacyNames.resolve(dataSourcesFile.toAbsolutePath().getParent(),
                ColorConfig.FILE_NAME, ColorConfig.LEGACY_FILE_NAME);
    }

    /** Liest CI-Farben und prüft sie; ohne Datei leer. */
    public ColorConfig loadColors(Path file) throws ConfigException {
        if (!Files.exists(file)) {
            return ColorConfig.EMPTY;
        }
        ColorConfig colors = read(file, ColorConfig.class);
        List<String> problems = colors.problems();
        if (!problems.isEmpty()) {
            throw new ConfigException(file.toString(), problems);
        }
        return colors;
    }

    /** Schreibt eine Präsentationskonfiguration (für die spätere Oberfläche). */
    public void savePresentation(PresentationConfig config, Path file) throws IOException {
        mapper.writeValue(file.toFile(), toJson(config));
    }

    /** Inhalt einer Konfigurationsdatei zum Speichern, mit aktueller {@code formatVersion} als erstem Feld. */
    public com.fasterxml.jackson.databind.node.ObjectNode toJson(Object config) {
        return format.toTree(mapper, config);
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    private <T> T read(Path file, Class<T> type) throws ConfigException {
        String source = file.toString();
        if (!Files.isRegularFile(file)) {
            throw new ConfigException(source, List.of(tr("Datei nicht gefunden")));
        }
        try {
            JsonNode tree = mapper.readTree(file.toFile());
            if (tree == null || tree.isMissingNode() || tree.isNull()) {
                throw new ConfigException(source, List.of(tr("Datei ist leer")));
            }
            int version = format.versionOf(tree, source);
            T value;
            if (version < format.current() && tree instanceof ObjectNode object) {
                value = mapper.treeToValue(format.migrate(object, type, version), type);
            } else {
                // direkt aus der Datei, damit Fehlermeldungen Zeile und Spalte nennen
                value = mapper.readValue(file.toFile(), type);
            }
            if (value == null) {
                throw new ConfigException(source, List.of(tr("Datei ist leer")));
            }
            return value;
        } catch (UnrecognizedPropertyException e) {
            throw new ConfigException(source, describeUnknownProperty(e), e);
        } catch (InvalidFormatException e) {
            throw new ConfigException(source, tr("Ungültiger Wert '%s' bei %s", e.getValue(), e.getPathReference())
                    + location(e), e);
        } catch (JsonProcessingException e) {
            throw new ConfigException(source, tr("Ungültiges JSON: %s", e.getOriginalMessage()) + location(e), e);
        } catch (IOException e) {
            throw new ConfigException(source, tr("Datei nicht lesbar: %s", e.getMessage()), e);
        }
    }

    private static String describeUnknownProperty(UnrecognizedPropertyException e) {
        if ("password".equalsIgnoreCase(e.getPropertyName())) {
            return tr("Passwörter gehören nicht in die Konfiguration; stattdessen 'passwordEnv' mit dem Namen"
                    + " einer Umgebungsvariable angeben") + location(e);
        }
        return tr("Unbekanntes Feld '%s'", e.getPropertyName()) + location(e)
                + tr("; erlaubt: %s", e.getKnownPropertyIds());
    }

    private static String location(JsonProcessingException e) {
        var loc = e.getLocation();
        return loc == null ? "" : tr(" (Zeile %d, Spalte %d)", loc.getLineNr(), loc.getColumnNr());
    }
}
