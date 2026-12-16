package com.pptupdater.core.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import java.util.Optional;

/**
 * Content of the central {@code datasources.json} that all presentations use.
 *
 * @param datasources data sources
 * @param colors      corporate colors from {@code colors.json} next to it (not part of {@code datasources.json}; empty if
 *                    the file is missing)
 * @param baseDir     folder of {@code datasources.json} (not saved)
 * @param library     query libraries from {@code libraries.json} next to it (not saved)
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

    /** Copy with other corporate colors. */
    public DataSourcesConfig withColors(ColorConfig newColors) {
        return new DataSourcesConfig(datasources, newColors, baseDir, library);
    }

    /**
     * Copy with the folder against which relative H2 paths ({@code jdbc:h2:file:./data}) are resolved – the folder
     * of {@code datasources.json}; not saved.
     */
    public DataSourcesConfig withBaseDir(java.nio.file.Path dir) {
        return new DataSourcesConfig(datasources, colors, dir, library);
    }

    /** Copy with other query libraries. */
    public DataSourcesConfig withLibrary(com.pptupdater.core.library.QueryLibrary newLibrary) {
        return new DataSourcesConfig(datasources, colors, baseDir, newLibrary);
    }

    /** Data source with resolved relative H2 paths (for connecting). */
    public Optional<DataSourceConfig> resolved(String id) {
        return find(id).map(ds -> ds.resolvedAgainst(baseDir));
    }

    public Optional<DataSourceConfig> find(String id) {
        return datasources.stream().filter(ds -> ds.id() != null && ds.id().equals(id)).findFirst();
    }
}
