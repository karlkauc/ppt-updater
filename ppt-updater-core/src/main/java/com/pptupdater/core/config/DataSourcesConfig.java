package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import java.util.Optional;

/**
 * Inhalt der zentralen {@code datasources.json}, die alle Präsentationen nutzen.
 *
 * @param datasources Datenquellen
 * @param colors      CI-Farben aus {@code farben.json} daneben (nicht Teil der {@code datasources.json}; leer, wenn
 *                    die Datei fehlt)
 * @param baseDir     Ordner der {@code datasources.json} (nicht gespeichert)
 * @param library     Abfrage-Bibliotheken aus {@code bibliotheken.json} daneben (nicht gespeichert)
 */
public record DataSourcesConfig(List<DataSourceConfig> datasources, @JsonIgnore ColorConfig colors,
                                @JsonIgnore java.nio.file.Path baseDir,
                                @JsonIgnore com.pptupdater.core.library.QueryLibrary library) {

    public DataSourcesConfig {
        datasources = datasources == null ? List.of() : List.copyOf(datasources);
        colors = colors == null ? ColorConfig.EMPTY : colors;
        library = library == null ? com.pptupdater.core.library.QueryLibrary.EMPTY : library;
    }

    public DataSourcesConfig(List<DataSourceConfig> datasources, ColorConfig colors, java.nio.file.Path baseDir) {
        this(datasources, colors, baseDir, null);
    }

    public DataSourcesConfig(List<DataSourceConfig> datasources) {
        this(datasources, ColorConfig.EMPTY, null);
    }

    public DataSourcesConfig(List<DataSourceConfig> datasources, ColorConfig colors) {
        this(datasources, colors, null);
    }

    /** Kopie mit anderen CI-Farben. */
    public DataSourcesConfig withColors(ColorConfig newColors) {
        return new DataSourcesConfig(datasources, newColors, baseDir, library);
    }

    /**
     * Kopie mit dem Ordner, gegen den relative H2-Pfade ({@code jdbc:h2:file:./daten}) aufgelöst werden – der Ordner
     * der {@code datasources.json}; wird nicht gespeichert.
     */
    public DataSourcesConfig withBaseDir(java.nio.file.Path dir) {
        return new DataSourcesConfig(datasources, colors, dir, library);
    }

    /** Kopie mit anderen Abfrage-Bibliotheken. */
    public DataSourcesConfig withLibrary(com.pptupdater.core.library.QueryLibrary newLibrary) {
        return new DataSourcesConfig(datasources, colors, baseDir, newLibrary);
    }

    /** Datenquelle mit aufgelösten relativen H2-Pfaden (zum Verbinden). */
    public Optional<DataSourceConfig> resolved(String id) {
        return find(id).map(ds -> ds.resolvedAgainst(baseDir));
    }

    public Optional<DataSourceConfig> find(String id) {
        return datasources.stream().filter(ds -> ds.id() != null && ds.id().equals(id)).findFirst();
    }
}
