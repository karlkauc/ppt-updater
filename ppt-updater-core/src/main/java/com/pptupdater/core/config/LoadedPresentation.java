package com.pptupdater.core.config;

import static com.pptupdater.core.i18n.I18n.tr;

import java.nio.file.Path;

/**
 * Eine geladene Präsentationskonfiguration zusammen mit ihrem Speicherort,
 * gegen den relative Pfade aufgelöst werden.
 */
public record LoadedPresentation(PresentationConfig config, Path configFile) {

    public LoadedPresentation {
        configFile = configFile.toAbsolutePath().normalize();
    }

    /** Pfad der Vorlage; relativ zur Konfigurationsdatei, falls nicht absolut. */
    public Path templatePath() {
        return baseDir().resolve(config.template()).normalize();
    }

    /** Format der Vorlage nach ihrer Endung; PowerPoint, wenn die Endung keinem Format gehört. */
    public com.pptupdater.core.document.DocumentFormat format() {
        return config.format();
    }

    /**
     * Abfrage eines Bindings: der Text aus {@code query} oder der Inhalt von {@code queryFile}
     * (relativ zur Konfiguration, UTF-8); {@code null} ohne Abfrage.
     *
     * @throws ConfigException wenn die Datei nicht lesbar ist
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
     * Abfrage eines Bindings mit Datenquelle: aus {@code query}, {@code queryFile} oder der Abfrage-Bibliothek
     * ({@code libraryQuery}; die Datenquelle des Bindings hat Vorrang vor {@code @source}).
     *
     * @throws ConfigException wenn die Datei nicht lesbar oder die Bibliotheks-Abfrage nicht vorhanden bzw. fehlerhaft ist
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

    /** Pfad der Abfrage-Datei eines Bindings. */
    public Path queryFile(BindingConfig binding) {
        return resolve(binding.queryFile());
    }

    /**
     * Werte-Abfrage des Serienlaufs: {@code query} oder der Inhalt von {@code queryFile}; {@code null} ohne Serie
     * oder ohne Abfrage.
     *
     * @throws ConfigException wenn die Datei nicht lesbar ist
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

    /** Pfad relativ zur Konfiguration auflösen. */
    public Path resolve(String path) {
        return baseDir().resolve(path.strip()).normalize();
    }

    /** Verzeichnis der Konfigurationsdatei. */
    public Path baseDir() {
        return configFile.getParent();
    }
}
