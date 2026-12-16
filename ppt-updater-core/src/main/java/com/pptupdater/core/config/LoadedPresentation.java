package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.nio.file.Path;

/**
 * A loaded presentation configuration together with its location,
 * against which relative paths are resolved.
 */
public record LoadedPresentation(PresentationConfig config, Path configFile) {

    public LoadedPresentation {
        configFile = configFile.toAbsolutePath().normalize();
    }

    /** Path of the template; relative to the configuration file if not absolute. */
    public Path templatePath() {
        return baseDir().resolve(config.template()).normalize();
    }

    /** Format of the template by its extension; PowerPoint if the extension belongs to no format. */
    public com.pptupdater.core.document.DocumentFormat format() {
        return config.format();
    }

    /**
     * Query of a binding: the text from {@code query} or the content of {@code queryFile}
     * (relative to the configuration, UTF-8); {@code null} without a query.
     *
     * @throws ConfigException if the file cannot be read
     */
    public String query(BindingConfig binding) throws ConfigException {
        if (!binding.hasQueryFile()) {
            return binding.query();
        }
        Path file = queryFile(binding);
        try {
            return java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            throw new ConfigException(configFile.toString(), java.util.List.of(
                    tr("Binding '%s': Abfrage-Datei nicht lesbar: %s", binding.shape(), file)));
        }
    }

    /**
     * Query of a binding with data source: from {@code query}, {@code queryFile} or the query library
     * ({@code libraryQuery}; the data source of the binding takes precedence over {@code @source}).
     *
     * @throws ConfigException if the file cannot be read or the library query is missing or faulty
     */
    public com.pptupdater.core.library.ResolvedQuery resolveQuery(BindingConfig binding,
            com.pptupdater.core.library.QueryLibrary library) throws ConfigException {
        if (!binding.hasLibraryQuery()) {
            return com.pptupdater.core.library.ResolvedQuery.direct(binding.source(), query(binding));
        }
        var lookup = library.find(binding.libraryQuery());
        if (!lookup.found()) {
            throw new ConfigException(configFile.toString(), lookup.problems().stream()
                    .map(p -> tr("Binding '%s': %s", binding.shape(), p)).toList());
        }
        var q = lookup.query();
        String source = binding.source() != null && !binding.source().isBlank() ? binding.source() : q.source();
        return new com.pptupdater.core.library.ResolvedQuery(source, q.sql(), q, binding.arguments());
    }

    /** Path of the query file of a binding. */
    public Path queryFile(BindingConfig binding) {
        return resolve(binding.queryFile());
    }

    /**
     * Values query of the series run: {@code query} or the content of {@code queryFile}; {@code null} without a series
     * or without a query.
     *
     * @throws ConfigException if the file cannot be read
     */
    public String seriesQuery() throws ConfigException {
        SeriesConfig series = config.series();
        if (series == null || !series.hasQueryFile()) {
            return series == null ? null : series.query();
        }
        Path file = resolve(series.queryFile());
        try {
            return java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            throw new ConfigException(configFile.toString(), java.util.List.of(
                    tr("Serienlauf: Abfrage-Datei nicht lesbar: %s", file)));
        }
    }

    /** Resolves a path relative to the configuration. */
    public Path resolve(String path) {
        return baseDir().resolve(path.strip()).normalize();
    }

    /** Folder of the configuration file. */
    public Path baseDir() {
        return configFile.getParent();
    }
}
